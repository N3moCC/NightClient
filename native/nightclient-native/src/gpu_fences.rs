use crate::gl_api::{
    GlApi, GLsync, GL_ALREADY_SIGNALED, GL_CONDITION_SATISFIED, GL_SYNC_FLUSH_COMMANDS_BIT,
    GL_SYNC_GPU_COMMANDS_COMPLETE, GL_TIMEOUT_EXPIRED,
};

#[derive(Clone, Copy)]
enum Slot {
    Free,
    Reserved,
    InFlight(GLsync),
    Unavailable,
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum FenceStatus {
    Signaled,
    Pending,
    Failed,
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
        let mut flushed = false;
        self.acquire(|sync| {
            let flags = if flushed { 0 } else { GL_SYNC_FLUSH_COMMANDS_BIT };
            let result = (gl.glClientWaitSync)(sync, flags, 0);
            match result {
                GL_ALREADY_SIGNALED | GL_CONDITION_SATISFIED => {
                    (gl.glDeleteSync)(sync);
                    FenceStatus::Signaled
                }
                GL_TIMEOUT_EXPIRED => {
                    flushed = true;
                    FenceStatus::Pending
                }
                _ => {
                    // GL_WAIT_FAILED or unexpected error: delete the sync object and
                    // permanently retire this slot so it is never reused or re-polled.
                    (gl.glDeleteSync)(sync);
                    FenceStatus::Failed
                }
            }
        })
    }

    fn acquire(&mut self, mut poll_fence: impl FnMut(GLsync) -> FenceStatus) -> Option<usize> {
        for offset in 0..N {
            let index = (self.next + offset) % N;
            let available = match self.slots[index] {
                Slot::Free => true,
                Slot::InFlight(sync) => match poll_fence(sync) {
                    FenceStatus::Signaled => true,
                    FenceStatus::Pending => false,
                    FenceStatus::Failed => {
                        self.slots[index] = Slot::Unavailable;
                        false
                    }
                },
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
                if sync == signaled {
                    FenceStatus::Signaled
                } else {
                    FenceStatus::Pending
                }
            }),
            Some(1)
        );
        assert_eq!(polled, [pending, signaled]);
        assert_eq!(ring.acquire(|_| FenceStatus::Pending), Some(2));
        assert_eq!(ring.acquire(|_| FenceStatus::Pending), None);
        assert_eq!(
            ring.acquire(|sync| {
                if sync == pending {
                    FenceStatus::Signaled
                } else {
                    FenceStatus::Pending
                }
            }),
            Some(0)
        );
    }

    #[test]
    fn failed_fence_and_active_reservation_stay_unavailable() {
        let mut ring = GpuFences::<2>::new();
        ring.slots[0] = Slot::Unavailable;
        assert_eq!(ring.acquire(|_| panic!("no fence to query")), Some(1));
        assert_eq!(ring.acquire(|_| panic!("no fence to query")), None);
    }

    #[test]
    fn wait_failed_retires_slot_without_repolling() {
        let mut ring = GpuFences::<2>::new();
        let broken = 4usize as GLsync;
        ring.slots = [Slot::InFlight(broken), Slot::Free];

        let mut polls = 0usize;
        assert_eq!(
            ring.acquire(|sync| {
                assert_eq!(sync, broken);
                polls += 1;
                FenceStatus::Failed
            }),
            Some(1)
        );
        assert_eq!(polls, 1);
        assert_eq!(ring.acquire(|_| panic!("failed slot should stay unavailable")), None);
    }
}
