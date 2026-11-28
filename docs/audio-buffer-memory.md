# Audio buffer memory model

Suling distinguishes an owned PCM allocation from a borrowed view over that
allocation.

## Ownership

- AudioBuffer is the owner-facing, closeable contract.
- AudioBufferView is a non-owning view. It does not keep storage alive and
  checks the owner on each access.
- AudioMemoryAllocator creates owned buffers. The caller must close every
  returned buffer.
- HeapAudioMemoryAllocator is the portable Java heap implementation.
- FfmAudioMemoryAllocator uses the JDK Foreign Function & Memory API and an
  arena dedicated to each allocation.

Closing an owner is idempotent. Access through the owner or any previously
created view fails after close. A view cannot close its owner. FFM allocations
use shared arenas so valid access is not restricted to the allocating thread;
callers must still coordinate closure with concurrent readers and writers.

## Layout and bounds

Buffers contain interleaved PCM frames described by PcmAudioFormat.
Allocation size is calculated with checked long arithmetic. The heap
allocator rejects allocations larger than a Java byte array can represent.
Views and slices are expressed in sample frames, keeping sub-view boundaries
aligned to the complete interleaved channel frame.

The byte-level accessors deliberately do not impose sample conversion,
clipping, channel interpretation, or codec policy. Those belong in separate
DSP/conversion APIs.

## Native access

FFM storage is released when its owning buffer is closed. The implementation
does not expose raw addresses or unscoped native segments. Applications using
native allocations must enable native access for the Suling module as
documented in the module descriptor and deployment guidance.

## Future storage implementations

The allocator contract remains independent of the heap and FFM strategies.
Buffer pooling is deferred until there is a concrete streaming workload and a
bounded reuse policy.
