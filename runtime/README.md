# The Link runtime

`sources/` is a copy. Do not edit it.

- From runtime-kotlin, at the commit in `COMMIT`: the core, the coroutines layer, the UDP driver, the Bluetooth driver, the
  encryption through the crypto library of the platform, and the host of firmware updates. The scripted device of its tests
  and the check of signatures come along for the tests of this app; they are not in the app.
- From link, at the commit in `LINK_COMMIT`: `updates/generated` and `updates/schema`, which protoc-gen-link and protoc made
  from `updates.proto`.

Change the code there, then run `tools/sync-runtime.sh RUNTIME_KOTLIN COMMIT LINK LINK_COMMIT`.
