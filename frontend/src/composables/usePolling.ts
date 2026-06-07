import { onBeforeUnmount, ref } from 'vue'

export function usePolling(task: () => Promise<void>, intervalMs = 1500) {
  const polling = ref(false)
  let timer: number | null = null

  const stop = () => {
    if (timer !== null) {
      window.clearInterval(timer)
      timer = null
    }
    polling.value = false
  }

  const start = () => {
    stop()
    polling.value = true
    timer = window.setInterval(() => {
      void task()
    }, intervalMs)
  }

  onBeforeUnmount(stop)

  return { polling, start, stop }
}
