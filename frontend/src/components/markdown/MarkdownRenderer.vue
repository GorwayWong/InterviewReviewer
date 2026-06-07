<template>
  <div class="markdown-body" v-html="html" />
</template>

<script setup lang="ts">
import DOMPurify from 'dompurify'
import MarkdownIt from 'markdown-it'
import markdownItKatex from 'markdown-it-katex'
import { computed } from 'vue'

const props = defineProps<{
  source?: string | null
}>()

const md = new MarkdownIt({
  html: false,
  linkify: true,
  breaks: true,
})

md.use(markdownItKatex)

const html = computed(() => {
  const rendered = md.render(props.source || '')
  return DOMPurify.sanitize(rendered, {
    USE_PROFILES: { html: true },
    ALLOWED_URI_REGEXP: /^(?:(?:https?|mailto|tel):|[^a-z]|[a-z+.-]+(?:[^a-z+.-:]|$))/i,
  })
})
</script>
