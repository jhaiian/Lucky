use std::os::fd::OwnedFd;

use lucky_ffmpeg::{ChannelLayout, DecodeStatus, Decoder, Frame, Input, Packet, Resampler, sys};

use crate::audio::rescale_us;

const MAX_READ_BYTES: u64 = 1024 * 1024 * 1024;

pub struct AudioReader {
    input: Input,
    decoder: Decoder,
    resampler: Resampler,
    packet: Packet,
    audio: usize,
    seek_streams: Vec<usize>,
    time_base: sys::AVRational,
}

impl AudioReader {
    pub fn open(fd: OwnedFd, track: Option<usize>, sample_rate: i32) -> Result<Self, String> {
        let input = Input::open_fd(fd).map_err(|error| error.to_string())?;
        if !input.seekable() {
            return Err("the media cannot be seeked".into());
        }
        let audio = track
            .or_else(|| input.best_stream(sys::AVMediaType::AVMEDIA_TYPE_AUDIO))
            .ok_or_else(|| "no audio stream".to_string())?;
        let stream = input.stream(audio).ok_or_else(|| "no audio stream".to_string())?;
        let time_base = unsafe { (*stream).time_base };
        let decoder = Decoder::open(stream, 1).map_err(|error| error.to_string())?;
        let packet = Packet::new().map_err(|error| error.to_string())?;
        let mut seek_streams = vec![audio];
        seek_streams.extend(input.best_stream(sys::AVMediaType::AVMEDIA_TYPE_VIDEO));
        Ok(Self { input, decoder, resampler: Resampler::new(sample_rate, ChannelLayout::MONO), packet, audio, seek_streams, time_base })
    }

    pub fn seek(&mut self, position_ms: i64, samples: &mut Vec<f32>) -> Option<i64> {
        self.input.set_read_budget(Some(MAX_READ_BYTES));
        self.input.keep_only_streams(&self.seek_streams);
        let moved = self.input.seek(position_ms.max(0).saturating_mul(1000)).is_ok();
        if !moved && position_ms > 0 {
            return None;
        }
        self.input.keep_only_streams(&[self.audio]);
        self.decoder.flush();
        self.resampler.reset();
        samples.clear();
        let first = self.next_frame()?;
        let started_ms = match first.timestamp() {
            Some(timestamp) => (rescale_us(timestamp, self.time_base) - self.input.start_time_us()) / 1000,
            None => position_ms,
        };
        self.append(&first, samples);
        Some(started_ms.max(0))
    }

    pub fn read(&mut self, samples: &mut Vec<f32>) -> Option<usize> {
        let frame = self.next_frame()?;
        Some(self.append(&frame, samples))
    }

    fn append(&mut self, frame: &Frame, samples: &mut Vec<f32>) -> usize {
        match self.resampler.convert(frame, samples) {
            Ok(count) => count,
            Err(error) => {
                log::debug!("skipped audio while listening: {error}");
                0
            }
        }
    }

    fn next_frame(&mut self) -> Option<Frame> {
        loop {
            match self.decoder.receive() {
                Ok(DecodeStatus::Frame(frame)) => return Some(frame),
                Ok(DecodeStatus::Finished) => return None,
                Ok(DecodeStatus::NeedsInput) => {}
                Err(error) => log::debug!("skipped audio while listening: {error}"),
            }
            loop {
                self.input.read(&mut self.packet).ok()?;
                if self.packet.stream_index() as usize == self.audio {
                    break;
                }
            }
            if let Err(error) = self.decoder.send(Some(&self.packet)) {
                log::debug!("skipped audio while listening: {error}");
            }
        }
    }
}
