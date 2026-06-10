import { ref, watchEffect } from 'vue'

const THEME_KEY = 'interreview:theme'

const theme = ref<'dark' | 'light'>(
  (window.localStorage.getItem(THEME_KEY) as 'dark' | 'light') || 'dark',
)

function applyTheme(t: 'dark' | 'light') {
  document.documentElement.classList.toggle('light', t === 'light')
  window.localStorage.setItem(THEME_KEY, t)
}

watchEffect(() => applyTheme(theme.value))

export function useTheme() {
  const toggle = () => {
    theme.value = theme.value === 'dark' ? 'light' : 'dark'
  }

  return {
    theme,
    isDark: () => theme.value === 'dark',
    toggle,
  }
}
