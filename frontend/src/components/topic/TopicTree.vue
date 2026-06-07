<template>
  <div class="topic-tree">
    <div class="topic-tree__header">
      <span>主题筛选</span>
      <el-button text size="small" @click="clearSelected">清空</el-button>
    </div>
    <el-tree
      v-loading="loading"
      :data="tree"
      node-key="id"
      show-checkbox
      default-expand-all
      :props="treeProps"
      :checked-keys="selectedTopicIds"
      empty-text="暂无主题"
      @check="handleCheck"
    />
  </div>
</template>

<script setup lang="ts">
import type { UUID } from '@/types/api'
import type { TopicNode } from '@/types/topic'

defineProps<{
  tree: TopicNode[]
  selectedTopicIds: UUID[]
  loading?: boolean
}>()

const emit = defineEmits<{
  'update:selectedTopicIds': [ids: UUID[]]
  change: [ids: UUID[]]
}>()

const treeProps = {
  label: 'name',
  children: 'children',
}

function handleCheck(_node: TopicNode, checked: { checkedKeys: UUID[] }) {
  emit('update:selectedTopicIds', checked.checkedKeys)
  emit('change', checked.checkedKeys)
}

function clearSelected() {
  emit('update:selectedTopicIds', [])
  emit('change', [])
}
</script>
