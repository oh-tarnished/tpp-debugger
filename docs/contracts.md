# Contracts

A contract tells the app what the device's messages mean: the names, the fields, the rules and the numbers on the wire.
The forms, the tests and the decoded values all come from it.

| Built in | Made from | For |
| --- | --- | --- |
| Thermometer, 4-byte messages | `RawThermometer.kt`, written by hand | The ESP32-S3 thermometer example |
| Thermometer, `thermo.proto` | `thermo.binpb` and `thermo.link.json` | The starter service of the Link repository |
| BuildLight, `buildlight.proto` | `buildlight.binpb` and `buildlight.link.json` | The build light of the firmware repository |
| Updates, `updates.proto` | `updates.binpb` and `updates.link.json` | [Firmware updates](firmware.md) of a board |

You can add your own in the app, without building it again.

## Add your service

1. Write the descriptor set of your `.proto`, with its imports and its comments. The comments become the help text in
   the app.

   ```sh
   protoc --include_imports --include_source_info --descriptor_set_out=NAME.binpb -I PROTO_FOLDER path/to/your.proto
   ```

2. Generate the numbers with `protoc-gen-link` from the [link](https://github.com/the-protobuf-project/link)
   repository, with the target `contract`. It writes a `.link.json` file.
   When the link has several services, name every `.proto` in the first step.
3. Copy both files to the phone.
4. In the app, open **Targets**, then **Add contract**, choose the two files, and tap **Keep this contract**.

The contract is then offered wherever you choose one, marked "yours". Adding the same service again replaces the older
one. **Targets** also deletes it.

The device must be built from the same `.proto`. When it is not, Health says "The contracts differ".

A message with the numbers `hue_degrees`, `saturation_percent` and `brightness_percent` side by side gets color sliders in
its form. The device gets each change while a finger moves, one call at a time.

The app reads every service in the `.link.json`, because they share one link. It can receive topics and make calls with
one answer or a stream of answers. It cannot send a stream of requests yet.

## What is checked

The two files may come from anywhere, so the app checks them in full before it keeps them, and again each time it
starts. It says in one sentence what is wrong.

| Check | Limit or rule |
| --- | --- |
| Size | 4 MB for the descriptor set, 1 MB for the `.link.json` |
| Descriptor set | Every import is inside, and the types fit together |
| Numbers | No number is used twice, and the table has no gap |
| Digests | Each follows from the one before, as section 9.3 of the Link specification says |
| Both together | The same services, methods, messages and kinds of stream |
| Size of a message | At most 400 fields, with the messages inside it |

The app cannot check that the files describe your device. It also cannot recompute the digest of the message types, so
it takes that one from the file. The check finds mistakes; it does not prove who made the files.

The files stay in the private folder of the app, at most 32 contracts. The end-to-end tests of an added contract ask
first, because the app cannot know what its calls do.

## Refresh the built-in contracts

[`tools/make-contracts.sh`](../tools/make-contracts.sh) writes the files of the three services again. It needs
`protoc`, `kiln` and checkouts of the link and the firmware repository:

```sh
tools/make-contracts.sh ../embedded/link ../embedded/firmware
```
