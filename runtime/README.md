# The Link runtime

`sources/` is a copy of the main sources of runtime-kotlin at the commit in `COMMIT`: the core, the coroutines layer, the
UDP driver, the Bluetooth driver and the encryption through the crypto library of the platform. Do not edit it: change runtime-kotlin, then run `tools/sync-runtime.sh REPOSITORY COMMIT`.
