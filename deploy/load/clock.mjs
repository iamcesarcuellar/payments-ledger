// The machine's clock, as a run saw it (ADR 258). The clock of a virtual machine may run slow and be put forward every so
// often, and whatever was under way would count that jump as time that passed. How long the machine has been up does not jump:
// what the clock moved beyond it, between two of the run's samples (watch.sh), did. Plain Node, no packages.
import { existsSync, readFileSync } from 'node:fs'

// In milliseconds. Less than this is the time between asking for the one and for the other.
const JUMP = 100

/** The clock of the run that left these samples. One whose samples do not say how long the machine had been up never jumped. */
export function clockOf(file) {
  const [head, ...lines] = existsSync(file) ? readFileSync(file, 'utf8').trim().split('\n') : ['']
  const column = head.split(',').indexOf('uptime')
  const jumps = []
  let first
  let before
  for (const line of column < 0 ? [] : lines) {
    const fields = line.split(',')
    const sample = { at: Number(fields[0]), up: Number(fields[column]) * 1000 }
    if (!(sample.up > 0) || sample.at === before?.at) continue
    first ??= sample
    if (before !== undefined) {
      const by = Math.round(sample.at - before.at - (sample.up - before.up))
      // When it was, between the two, is not known: each instant is on the side of the sample nearer to it.
      if (Math.abs(by) > JUMP) jumps.push({ at: (before.at + sample.at) / 2, by })
    }
    before = sample
  }
  /** What the clock jumped between two of its instants, in milliseconds. */
  const jumped = (from, to) => jumps.reduce((all, { at, by }) => (at > from && at <= to ? all + by : all), 0)
  const all = jumped(-Infinity, Infinity)
  return {
    jumped,
    /** An instant of the clock, without its jumps before it. */
    steady: (instant) => instant - jumped(-Infinity, instant),
    // What the run says of it: how often it jumped, by how many seconds in all, and what share of the time that was.
    says: {
      jumps: jumps.length,
      seconds: Number((all / 1000).toFixed(1)),
      share: all === 0 ? 0 : Number((all / (before.at - first.at)).toFixed(4)),
    },
  }
}
