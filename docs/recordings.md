# Recordings

**Share** on the Traffic screen saves the session as a `.jsonl` file: one JSON object in each line. The first line says
what was recorded. Each line after it is one event, oldest first. A recording holds at most the last 2000 events.

## The first line

| Name | Meaning |
| --- | --- |
| `target`, `carrier`, `contract` | The device, how it was reached, and what it speaks |
| `protected` | true when the link was encrypted. The recording itself never is |
| `received`, `sent` | Messages in each direction |
| `sent_again`, `dropped`, `refused`, `reconnects` | The other counts of the Health screen |
| `events` | How many lines follow |

## Each event

| Name | Meaning |
| --- | --- |
| `ms` | When it happened, in milliseconds since the session started |
| `way` | `received`, `sent`, or null for something about the session |
| `kind`, `name`, `says` | What it was, its name in the contract, and its value in words |
| `tone` | `bad` for a problem |
| `on_purpose` | true when a test or Break it caused it; otherwise absent |
| `bytes` | The message in hexadecimal; absent when there is none |
| `fields` | `name`, `value`, and the `start` and `end` of the bytes that hold it |
| `facts` | How it travelled, such as the channel |

A recording contains everything that the device sent, and the address or name of the device. Read it before you give it
to somebody.
