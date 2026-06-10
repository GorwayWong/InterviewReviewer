<template>
  <div class="topic-tree">
    <div class="topic-tree__header">
      <span>主题</span>
      <el-button v-if="selectedTopicId" text size="small" @click="clearSelected">取消选择</el-button>
    </div>
    <el-tree
      ref="treeRef"
      v-loading="loading"
      :data="tree"
      node-key="id"
      highlight-current
      default-expand-all
      :props="treeProps"
      :current-node-key="selectedTopicId ?? undefined"
      empty-text="暂无主题"
      @current-change="handleCurrentChange"
    />
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import type { UUID } from '@/types/api'
import type { TopicNode } from '@/types/topic'

defineProps<{
  tree: TopicNode[]
  selectedTopicId: UUID | null
  loading?: boolean
}>()

const emit = defineEmits<{
  'update:selectedTopicId': [id: UUID | null]
  select: [id: UUID]
}>()

const treeRef = ref<InstanceType<any>>()

const treeProps = {
  label: 'name',
  children: 'children',
}

function handleCurrentChange(node: TopicNode) {
  emit('update:selectedTopicId', node.id)
  emit('select', node.id)
}

function clearSelected() {
  treeRef.value?.setCurrentKey(null)
  emit('update:selectedTopicId', null)
}
</script>
