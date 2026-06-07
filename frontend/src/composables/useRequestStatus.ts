import { computed, ref } from 'vue'

export function useRequestStatus() {
  const loading = ref(false)
  const error = ref<string | null>(null)

  const run = async <T>(task: () => Promise<T>) => {
    loading.value = true
    error.value = null
    try {
      return await task()
    } catch (err) {
      error.value = err instanceof Error ? err.message : '操作失败'
      throw err
    } finally {
      loading.value = false
    }
  }

  return {
    loading,
    error,
    hasError: computed(() => Boolean(error.value)),
    run,
  }
}
