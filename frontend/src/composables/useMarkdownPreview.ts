import { computed, type Ref } from 'vue'

export function useMarkdownPreview(markdown: Ref<string>) {
  return {
    hasMarkdown: computed(() => markdown.value.trim().length > 0),
  }
}
