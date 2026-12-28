// The modules of the app: the screens on the engine, the engine on Link, and what carries the packets to the device.

import { box, boxWidth, INK, line, SOURCE, svg } from "./kit/diagram.ts";

type Item = [name: string, note: string];
const row: Item[] = [
  ["app", "screens, Compose"],
  ["engine", "contract, log, tests"],
  ["link", "copied runtime"],
];
const carriers: Item[] = [
  ["Bluetooth LE", "module bluetooth"],
  ["UDP", "in the engine"],
  ["USB", "module usb"],
];
const gap = 40;
const mid = 120;
const w = row.map(([n, o]) => boxWidth(n, o));
const x: number[] = [20];
for (let i = 1; i <= row.length; i++) x.push(x[i - 1] + w[i - 1] + gap);
const cw = Math.max(...carriers.map(([n, o]) => boxWidth(n, o)));
const cy = [mid - 80, mid, mid + 80];
const dx = x[3] + cw + gap;
const dw = boxWidth("your device", "speaks Link");

export default svg(
  dx + dw + 20,
  240,
  "The app's screens use the engine, which uses the Link runtime. Its packets go over Bluetooth LE, UDP or USB to your device.",
  row.map(([n, o], i) => box(x[i], mid - 28, w[i], INK, n, o)).join("") +
    [0, 1].map((i) => line(x[i] + w[i], mid, x[i + 1] - 2, mid)).join("") +
    carriers
      .map(([n, o], i) => line(x[2] + w[2], mid, x[3] - 2, cy[i]) + box(x[3], cy[i] - 28, cw, INK, n, o) + line(x[3] + cw, cy[i], dx - 2, mid))
      .join("") +
    box(dx, mid - 28, dw, SOURCE, "your device", "speaks Link"),
);
