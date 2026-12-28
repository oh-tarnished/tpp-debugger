# Saving from the board

**Not available yet.** The app was meant to save three things from a board: its firmware, its last crash report and its
log. No service of Link can give them today, so the entry in Tools does nothing.

## What exists

| Part | Why it is not enough |
| --- | --- |
| `tpp.updates.v1.Updates` | It brings an image to the board and tells versions, a digest and the last attempts. It has no call that gives the image back |
| The records of [call tracing](https://github.com/the-protobuf-project/link/blob/main/docs/tracing.md) | They tell about calls, and they stay in the program that made them. The design names sending them over Link as a possibility and defines no message for it |
| Streams of Link | They can carry a large answer. What is missing is a service that uses them for this |

## What is needed

1. **A contract**, in the link repository next to `updates`. It needs two calls:
   - one that lists what the board can give: a name, a kind (firmware, crash report, log), a size, and a SHA-256 digest
     when the content does not change;
   - one that streams the bytes of one item from an offset, so that a lost connection does not start again at zero.
2. **A rule for content that changes.** A log grows while it is read. The board must either give a fixed copy or say
   which part is gone.
3. **A server in runtime-cpp** that reads the flash in small pieces: the slot of the running firmware, the partition of the
   crash report, and a ring for the log. Each platform needs its own reader.
4. **A decision about safety.** Firmware and crash reports can hold keys and passwords. So the board should give them only
   over a protected link, and the builder of the board should have to switch it on. With flash encryption, the board
   must also decide whether it gives the plain content.
5. **Then the app**: the list, a file on the phone with its digest checked, and the share sheet, as recordings have it.
