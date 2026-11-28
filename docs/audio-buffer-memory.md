# Audio buffer memory model

Suling distinguishes an owned PCM allocation from a borrowed view over that
allocation.

## Ownership

- AudioBuffer is the owner-facing, closeable contract.
- AudioBufferView is a non-owning view. It does not keep storage alive and
  checks the owner on each access.
- AudioMemoryAllocator creates owned buffers. The caller must close every
  returned buffer.
- HeapAudioMemoryAllocator is the initial portable implementation and uses
  Java heap storage.

Closing an owner is idempotent. Access through the owner or any previously
created view fails after close. A view cannot close its owner.

## Layout and bounds

Buffers contain interleaved PCM frames described by PcmAudioFormat.
Allocation size is calculated with checked long arithmetic. The heap
allocator rejects allocations larger than a Java byte array can represent.
Views and slices are expressed in sample frames, keeping sub-view boundaries
aligned to the complete interleaved channel frame.

The byte-level accessors deliberately do not impose sample conversion,
clipping, channel interpretation, or codec policy. Those belong in separate
DSP/conversion APIs.

## Future storage implementations

The allocator contract is independent of the heap implementation. A later
FFM-backed allocator can implement the same ownership and view semantics with
explicit arena/lifetime handling. Native storage must not be exposed as an
unscoped raw pointer or outlive its owner. Buffer pooling is deferred until
there is a concrete streaming workload and a bounded reuse policy.
