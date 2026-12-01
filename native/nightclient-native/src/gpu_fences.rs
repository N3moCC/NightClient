use crate::gl_api::{
    GlApi, GLsync, GL_ALREADY_SIGNALED, GL_CONDITION_SATISFIED, GL_SYNC_GPU_COMMANDS_COMPLETE,
};

#[derive(Clone, Copy)]
enum Slot {
    Free,
    Reserved,
    InFlight(GLsync),
    Unavailable,
}

pub struct GpuFences<const N: usize> {
    slots: [Slot; N],
    next: usize,
}

impl<const N: usize> GpuFences<N> {
    pub fn new() -> Self {
        Self {
            slots: [Slot::Free; N],
            next: 0,
        }
    }

    pub unsafe fn try_acquire(&mut self, gl: &GlApi) -> Option<usize> {
        self.acquire(|sync| {
            let result = (gl.glClientWaitSync)(sync, 0, 0);
            if result == GL_ALREADY_SIGNALED || result == GL_CONDITION_SATISFIED {
                (gl.glDeleteSync)(sync);
                return true;
            }
            false
        })
    }

    fn acquire(&mut self, mut retire_if_signaled: impl FnMut(GLsync) -> bool) -> Option<usize> {
        for offset in 0..N {
            let index = (self.next + offset) % N;
            let available = match self.slots[index] {
                Slot::Free => true,
                Slot::InFlight(sync) => retire_if_signaled(sync),
                Slot::Reserved | Slot::Unavailable => false,
            };
            if available {
                self.slots[index] = Slot::Reserved;
                self.next = (index + 1) % N;
                return Some(index);
            }
        }
        None
    }

    pub unsafe fn seal(&mut self, gl: &GlApi, index: usize) {
        debug_assert!(matches!(self.slots[index], Slot::Reserved));
        let sync = (gl.glFenceSync)(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        self.slots[index] = if sync.is_null() {
            Slot::Unavailable
        } else {
            Slot::InFlight(sync)
        };
    }

    pub unsafe fn destroy(&mut self, gl: &GlApi) {
        for slot in &mut self.slots {
            if let Slot::InFlight(sync) = *slot {
                (gl.glDeleteSync)(sync);
            }
            *slot = Slot::Unavailable;
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn scans_past_pending_fences_without_reusing_them() {
        let mut ring = GpuFences::<3>::new();
        let pending = std::ptr::dangling_mut::<std::ffi::c_void>();
        let signaled = 2usize as GLsync;
        ring.slots = [Slot::InFlight(pending), Slot::InFlight(signaled), Slot::Free];

        let mut polled = Vec::new();
        assert_eq!(
            ring.acquire(|sync| {
                polled.push(sync);
                sync == signaled
            }),
            Some(1)
        );
        assert_eq!(polled, [pending, signaled]);
        assert_eq!(ring.acquire(|_| false), Some(2));
        assert_eq!(ring.acquire(|_| false), None);
        assert_eq!(ring.acquire(|sync| sync == pending), Some(0));
    }

    #[test]
    fn failed_fence_and_active_reservation_stay_unavailable() {
        let mut ring = GpuFences::<2>::new();
        ring.slots[0] = Slot::Unavailable;
        assert_eq!(ring.acquire(|_| panic!("no fence to query")), Some(1));
        assert_eq!(ring.acquire(|_| panic!("no fence to query")), None);
    }
}
