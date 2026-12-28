use std::fs;
use std::time::{Duration, Instant};

use crate::performance_hint::PerformanceHint;

struct Cluster {
    cpu: usize,
    max_mhz: u32,
}

#[derive(Clone, Copy)]
struct CpuTime {
    running: Duration,
    queued: Duration,
}

pub struct Workers {
    threads: Vec<i32>,
    hint: Option<PerformanceHint>,
    clusters: Vec<Cluster>,
    sampled: Instant,
    spent: Option<CpuTime>,
}

impl Workers {
    pub fn of(decoder: &str, frame_interval: Duration) -> Self {
        let threads = threads_of(decoder);
        let hint = if threads.is_empty() { None } else { PerformanceHint::new(&threads, frame_interval * 3 / 4) };
        let spent = cpu_time(&threads);
        Self { threads, hint, clusters: clusters(), sampled: Instant::now(), spent }
    }

    pub fn report(&self, worked: Duration) {
        if let Some(hint) = &self.hint {
            hint.report(worked);
        }
    }

    pub fn log_load(&mut self) {
        let elapsed = self.sampled.elapsed().as_secs_f64();
        let previous = std::mem::replace(&mut self.spent, cpu_time(&self.threads));
        self.sampled = Instant::now();
        let (Some(before), Some(now)) = (previous, self.spent) else {
            return;
        };
        log::info!(
            "decoder threads: {:.1} of {} running, {:.1} waiting for a core, performance hints: {}, {}",
            (now.running - before.running).as_secs_f64() / elapsed,
            self.threads.len(),
            (now.queued - before.queued).as_secs_f64() / elapsed,
            self.hint.is_some(),
            self.clusters.iter().filter_map(describe_clock).collect::<Vec<_>>().join(", ")
        );
    }
}

fn threads_of(decoder: &str) -> Vec<i32> {
    let prefix = format!("av:{decoder:.7}:df");
    let Ok(tasks) = fs::read_dir("/proc/self/task") else {
        return Vec::new();
    };
    tasks
        .flatten()
        .filter(|task| fs::read_to_string(task.path().join("comm")).is_ok_and(|name| name.starts_with(&prefix)))
        .filter_map(|task| task.file_name().to_str()?.parse().ok())
        .collect()
}

fn cpu_time(threads: &[i32]) -> Option<CpuTime> {
    let mut total = CpuTime { running: Duration::ZERO, queued: Duration::ZERO };
    for thread in threads {
        let stat = fs::read_to_string(format!("/proc/self/task/{thread}/schedstat")).ok()?;
        let mut nanos = stat.split_whitespace().map_while(|value| value.parse().ok()).map(Duration::from_nanos);
        total.running += nanos.next()?;
        total.queued += nanos.next()?;
    }
    (!threads.is_empty()).then_some(total)
}

fn clock_mhz(cpu: usize, name: &str) -> Option<u32> {
    let khz: u32 = fs::read_to_string(format!("/sys/devices/system/cpu/cpu{cpu}/cpufreq/{name}")).ok()?.trim().parse().ok()?;
    Some(khz / 1000)
}

fn clusters() -> Vec<Cluster> {
    let mut clusters: Vec<Cluster> = Vec::new();
    for cpu in 0.. {
        let Some(max_mhz) = clock_mhz(cpu, "cpuinfo_max_freq") else {
            break;
        };
        if clusters.iter().all(|cluster| cluster.max_mhz != max_mhz) {
            clusters.push(Cluster { cpu, max_mhz });
        }
    }
    clusters
}

fn describe_clock(cluster: &Cluster) -> Option<String> {
    let Cluster { cpu, max_mhz } = *cluster;
    let now = clock_mhz(cpu, "scaling_cur_freq")?;
    let limit = clock_mhz(cpu, "scaling_max_freq").unwrap_or(max_mhz);
    Some(format!("cpu{cpu} at {now} MHz (limit {limit} of {max_mhz})"))
}
