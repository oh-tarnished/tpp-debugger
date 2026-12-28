# Encryption

The app can protect a link with a key that only the phone and the device have. Link then encrypts every message and
notices when somebody changed one.

> **Nobody independent has checked the design of this encryption yet.** Do not rely on it for anything that must stay
> secret or safe. The design is in section 10 of the
> [specification of Link](https://github.com/the-protobuf-project/link/blob/main/docs/spec.md).

<table align="center">
  <tr>
    <td align="center"><img src="assets/screens/encryption.png" alt="Encryption: no key yet, and the form for one" width="260"></td>
    <td align="center"><img src="assets/screens/encryption-kept.png" alt="Encryption: key 7 is kept" width="260"></td>
    <td align="center"><img src="assets/screens/health-key.png" alt="Health: the two keys are not the same" width="260"></td>
  </tr>
  <tr>
    <td align="center">No key yet</td>
    <td align="center">A key is kept</td>
    <td align="center">The keys differ</td>
  </tr>
</table>

## Give a key

1. Connect to the target once. If the device wants a protected link, Health says so.
2. Open **Tools**, then **Encryption**.
3. Write the number that the key has on the device, from 0 to 255.
4. Type the key as 64 hexadecimal digits, or choose a file. The file holds the 32 bytes themselves or the 64 digits.
5. **Connect again**.

Make a key with a good random source on the computer that builds the device, and use another key for each device:

```sh
openssl rand -hex 32 > link-key.txt
```

Delete the file from the phone afterwards; the app cannot do that for you. A file is better than pasting: what you
paste stays on the clipboard of the phone.

## What Health says

| It says | It means |
| --- | --- |
| Protected: Yes, with key 7 | Both sides proved that they have the key. |
| Protected: No | No key is kept for this target. Everybody in reach can read the messages. |
| The device wants a protected link | Add its key. |
| The key of this phone and the key of the device are not the same | Give the right key on one side. |
| The device has no key with the number 7 | The key may be right, but its number is not. |
| The device does not protect its links | The device was built without a key. |

**With a key, the app never connects without protection.** This also holds when the key cannot be opened any more, for
example after a reset of the phone's credentials. Give the key again then, or delete it.

## Where the key is

- The app encrypts it with a key that the Android Keystore makes and does not give out, and keeps the result in its private
  folder. Android's backup does not include it.
- It is bound to the target. A Bluetooth device that changes its address is another target and needs the key again.
  On a [USB cable](usb.md), all boards of one kind are one target.
- The app never shows it again, and never writes it into a log, a recording or the clipboard. Android keeps the
  Encryption screen out of screenshots and screen sharing.
- While a session runs, the key is in the memory of the app. It is overwritten at the end, as well as a managed runtime
  allows.

A [recording](recordings.md) of a protected session holds the messages as they were **before** they were encrypted.

## What was tested

The app was tested on a computer against a real Link peer over UDP, with a keystore that the tests bring along. The
Android Keystore, and the algorithms of a phone, have not been tried. A protected link should need Android 13, because
older versions are said to lack X25519. When something is missing, the app says what, and does not connect.
