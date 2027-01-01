use crate::details::{Details, TorrentFile};

pub fn has(bits: &[u8], index: u64) -> bool {
    bits.get((index / 8) as usize).is_some_and(|byte| byte & (0x80 >> (index % 8)) != 0)
}

pub fn clear(bits: &mut [u8], index: u64) {
    if let Some(byte) = bits.get_mut((index / 8) as usize) {
        *byte &= !(0x80 >> (index % 8));
    }
}

pub fn span(details: &Details, file: &TorrentFile) -> std::ops::Range<u64> {
    if file.length == 0 {
        return 0..0;
    }
    file.offset / details.piece_length..(file.offset + file.length).div_ceil(details.piece_length)
}

pub fn ready(details: &Details, bits: &[u8], file: &TorrentFile, position: u64, limit: u64) -> u64 {
    let end = file.offset + file.length;
    let start = file.offset + position;
    if start >= end {
        return 0;
    }
    let mut piece = start / details.piece_length;
    let mut reached = start;
    while reached < end && reached - start < limit && has(bits, piece) {
        piece += 1;
        reached = (piece * details.piece_length).min(end);
    }
    reached - start
}

pub fn held(details: &Details, bits: &[u8], file: &TorrentFile, from: u64, length: u64) -> u64 {
    let start = file.offset + from.min(file.length);
    let end = (start + length).min(file.offset + file.length);
    let mut total = 0;
    let mut reached = start;
    while reached < end {
        let piece = reached / details.piece_length;
        let next = ((piece + 1) * details.piece_length).min(end);
        if has(bits, piece) {
            total += next - reached;
        }
        reached = next;
    }
    total
}
