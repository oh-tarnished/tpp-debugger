# USB cable

The app can debug a board that is plugged into the phone. It speaks Link over the board's serial port.

> **This has never run on a phone or with a real board.** The tests use a pretend cable on a computer.

<table align="center">
  <tr>
    <td align="center"><img src="assets/screens/discover-usb.png" alt="Discover: a board on the USB cable, and a cable without a driver" width="260"></td>
    <td align="center"><img src="assets/screens/health-cable.png" alt="Health: the board is gone" width="260"></td>
  </tr>
  <tr>
    <td align="center">A board on the cable</td>
    <td align="center">The cable was pulled</td>
  </tr>
</table>

## Connect

1. Plug the board into the phone. Some phones need an adapter, and the phone gives the board its power.
2. Open **Targets**, then **Discover**. The board is at the top of the list.
3. Choose the contract and **Start debugging**. Android asks whether the app may use the board. It asks for each board.

When the cable is pulled or the board restarts, the session ends. Choose **Connect again** when the board is back.

## What the board needs

- **A standard serial port** (USB class CDC ACM). The ESP32-S3 has one in its own USB socket. The app has no driver for
  boards behind a CP210x, CH34x or FTDI chip, and Discover says so.
- **Link over that serial port**, with its frames for a stream of bytes. The app sets 115200 baud, 8 data bits, no
  parity, one stop bit.
- **The console somewhere else**, for example on UART0. Text between the frames does not stop Link, but Traffic shows it
  as unreadable packets.

## Two boards of one kind

The app knows a board by the kind of its USB chip, not by its serial number. So all boards of one kind are the same target to it,
and they share one [key](encryption.md). When two of them are plugged in at once, the second one is
another target, and which one is the second can change when you plug them in again.
