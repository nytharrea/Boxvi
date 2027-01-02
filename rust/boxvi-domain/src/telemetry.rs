use crate::models::SpeedTelemetrySnapshot;

const HISTORY_LEN: usize = 16;

#[derive(Debug, Clone)]
pub struct SpeedTelemetry {
    tb_down_hist: Vec<f32>,
    tb_up_hist: Vec<f32>,
    dev_down_hist: Vec<f32>,
}

impl Default for SpeedTelemetry {
    fn default() -> Self {
        Self::new()
    }
}

impl SpeedTelemetry {
    pub fn new() -> Self {
        Self {
            tb_down_hist: vec![0.0; HISTORY_LEN],
            tb_up_hist: vec![0.0; HISTORY_LEN],
            dev_down_hist: vec![0.0; HISTORY_LEN],
        }
    }

    pub fn push_torbox_bps(&mut self, down_bps: i64, up_bps: i64) {
        let down_mbps = (down_bps.max(0) as f32) / 1_000_000.0;
        let up_mbps = (up_bps.max(0) as f32) / 1_000_000.0;
        push_ring(&mut self.tb_down_hist, down_mbps);
        push_ring(&mut self.tb_up_hist, up_mbps);
    }

    pub fn push_device_bps(&mut self, dev_down_bps: i64) {
        let mbps = (dev_down_bps.max(0) as f32) / 1_000_000.0;
        push_ring(&mut self.dev_down_hist, mbps);
    }

    pub fn reset(&mut self) {
        self.tb_down_hist.fill(0.0);
        self.tb_up_hist.fill(0.0);
        self.dev_down_hist.fill(0.0);
    }

    pub fn snapshot(&self) -> SpeedTelemetrySnapshot {
        let has_non_zero = self.tb_down_hist.iter().any(|&v| v > 0.0001)
            || self.tb_up_hist.iter().any(|&v| v > 0.0001)
            || self.dev_down_hist.iter().any(|&v| v > 0.0001);
        SpeedTelemetrySnapshot {
            tb_down_hist: self.tb_down_hist.clone(),
            tb_up_hist: self.tb_up_hist.clone(),
            dev_down_hist: self.dev_down_hist.clone(),
            has_non_zero,
        }
    }
}

fn push_ring(buf: &mut Vec<f32>, val: f32) {
    if buf.len() >= HISTORY_LEN {
        buf.remove(0);
    }
    buf.push(val);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ring_buffer_preserves_length_and_nonzero_flag() {
        let mut t = SpeedTelemetry::new();
        assert!(!t.snapshot().has_non_zero);
        t.push_torbox_bps(50_000_000, 5_000_000);
        let s = t.snapshot();
        assert_eq!(s.tb_down_hist.len(), 16);
        assert!(s.has_non_zero);
        assert!((s.tb_down_hist[15] - 50.0).abs() < 0.01);
    }
}
