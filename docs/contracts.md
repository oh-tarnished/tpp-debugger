# Contracts

A contract tells the app what the device's messages mean: the names, the fields, the rules and the numbers on the wire.
The forms, the tests and the decoded values all come from it.

| Built in | Made from | For |
| --- | --- | --- |
| Thermometer, 4-byte messages | `RawThermometer.kt`, written by hand | The ESP32-S3 thermometer example |
| Thermometer, `thermo.proto` | `thermo.binpb` and `thermo.link.json` | The starter service of the Link repository |

You cannot load a `.proto` in the app yet. To add one, build it in.

## Add your service

1. Write the descriptor set of your `.proto`, with its comments. The comments become the help text in the app.

   ```sh
   protoc --include_imports --include_source_info \
       --descriptor_set_out=engine/src/main/resources/contracts/NAME.binpb \
       -I PROTO_FOLDER path/to/your.proto
   ```

2. Generate the numbers with `protoc-gen-link` from the [link](https://github.com/the-protobuf-project/link)
   repository. Copy its `.link.json` file beside the first one, as `NAME.link.json`.
3. Read both files with `ProtoContract.read(descriptors, numbers)`, as `ProtoContract.starter()` does.
4. Add the result to `CONTRACTS` in
   [`DebuggerModel.kt`](../app/src/main/kotlin/dev/tpp/debugger/model/DebuggerModel.kt).

The device must be built from the same `.proto`. When it is not, Health says "The contracts differ".

The app reads the first service of a file. It can receive topics and make calls with one answer or a stream of answers.
It cannot send a stream of requests yet.

## Refresh the built-in contract

[`tools/make-contracts.sh`](../tools/make-contracts.sh) writes both files of the starter service again. It needs
`protoc` and a checkout of the link repository:

```sh
tools/make-contracts.sh ../embedded/link
```
