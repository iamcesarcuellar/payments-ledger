import { useEffect, useState } from 'react'

/**
 * The browser's time, read again every so often: what a screen compares with an instant (a hold whose expiry has come)
 * keeps up while it stays open, and the render itself never reads the clock.
 */
export function useNow(every = 15_000): number {
  const [now, setNow] = useState(Date.now)
  useEffect(() => {
    const timer = window.setInterval(() => {
      setNow(Date.now())
    }, every)
    return () => {
      window.clearInterval(timer)
    }
  }, [every])
  return now
}
