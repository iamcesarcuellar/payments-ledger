/**
 * An event handler made of an asynchronous function: what it returns is not handed to React, which would not wait for
 * it. The panel's asynchronous handlers ask the shared confirmation first and then start a mutation, which keeps its own
 * errors; none of them is left to reject unseen.
 */
export function handler<A extends unknown[]>(run: (...args: A) => Promise<void>): (...args: A) => void {
  return (...args) => {
    void run(...args)
  }
}
