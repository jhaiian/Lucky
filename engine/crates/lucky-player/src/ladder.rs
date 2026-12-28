const PATIENCE: u32 = 5;
const MAX_PATIENCE: u32 = 60;

pub struct Ladder {
    level: u8,
    top: u8,
    calm: u32,
    patience: u32,
    eased: bool,
}

impl Ladder {
    pub fn new(top: u8) -> Self {
        Self { level: 0, top, calm: 0, patience: PATIENCE, eased: false }
    }

    pub fn level(&self) -> u8 {
        self.level
    }

    pub fn at_top(&self) -> bool {
        self.level == self.top
    }

    pub fn raise(&mut self, steps: u8) -> bool {
        self.calm = 0;
        if self.at_top() {
            return false;
        }
        if std::mem::take(&mut self.eased) {
            self.patience = (self.patience * 2).min(MAX_PATIENCE);
        }
        self.level = (self.level + steps).min(self.top);
        true
    }

    pub fn hold(&mut self) {
        self.calm = 0;
    }

    pub fn settle(&mut self) {
        self.calm += 1;
        if self.level == 0 {
            if self.calm >= MAX_PATIENCE {
                *self = Self::new(self.top);
            }
            return;
        }
        if self.calm >= self.patience {
            self.level -= 1;
            self.calm = 0;
            self.eased = true;
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn settle(ladder: &mut Ladder, windows: u32) {
        for _ in 0..windows {
            ladder.settle();
        }
    }

    #[test]
    fn climbing_stops_at_the_top() {
        let mut ladder = Ladder::new(3);
        ladder.raise(2);
        assert_eq!(ladder.level(), 2);
        ladder.raise(2);
        assert_eq!(ladder.level(), 3);
        assert!(ladder.at_top());
    }

    #[test]
    fn a_failed_descent_doubles_the_wait_for_the_next_one() {
        let mut ladder = Ladder::new(3);
        ladder.raise(1);
        settle(&mut ladder, PATIENCE);
        assert_eq!(ladder.level(), 0);
        ladder.raise(1);
        settle(&mut ladder, PATIENCE * 2 - 1);
        assert_eq!(ladder.level(), 1);
        ladder.settle();
        assert_eq!(ladder.level(), 0);
    }

    #[test]
    fn a_long_calm_stretch_restores_the_short_wait() {
        let mut ladder = Ladder::new(3);
        ladder.raise(1);
        settle(&mut ladder, PATIENCE);
        settle(&mut ladder, MAX_PATIENCE);
        ladder.raise(1);
        settle(&mut ladder, PATIENCE);
        assert_eq!(ladder.level(), 0);
    }
}
