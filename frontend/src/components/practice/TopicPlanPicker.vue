<template>
  <section class="topic-plan-picker" :class="{ 'topic-plan-picker--compact': compact }">
    <header class="topic-plan-picker__header">
      <span class="topic-plan-picker__label">
        <el-icon><CollectionIcon /></el-icon>
        主题计划
      </span>
      <h2>{{ title }}</h2>
      <p v-if="subtitle">{{ subtitle }}</p>
    </header>

    <div class="topic-plan-picker__body">
      <div class="topic-plan-picker__topics" v-loading="loading">
        <button
          v-for="topic in topics"
          :key="topic.id"
          type="button"
          class="topic-plan-picker__topic"
          :title="topic.path"
          :class="{
            'topic-plan-picker__topic--active': topic.id === selectedTopicId,
            'topic-plan-picker__topic--current': topic.id === currentTopicId,
          }"
          :style="{ paddingInlineStart: `${14 + topic.depth * 18}px` }"
          @click="emit('select-topic', topic.id)"
        >
          <span class="topic-plan-picker__topic-name">{{ topic.name }}</span>
          <span v-if="topic.id === currentTopicId" class="topic-plan-picker__badge">当前</span>
        </button>

        <el-empty v-if="!loading && topics.length === 0" description="暂无主题" />
      </div>

      <aside class="topic-plan-picker__settings">
        <div>
          <span class="topic-plan-picker__setting-label">完成天数</span>
          <el-radio-group
            :model-value="duration"
            class="topic-plan-picker__duration"
            @update:model-value="handleDurationChange"
          >
            <el-radio-button v-for="day in durationOptions" :key="day" :label="day">
              {{ day }}
            </el-radio-button>
          </el-radio-group>
        </div>

        <el-button
          type="primary"
          size="large"
          :icon="SwitchIcon"
          :disabled="!canSubmit"
          :loading="submitting"
          @click="emit('submit')"
        >
          {{ actionText }}
        </el-button>
      </aside>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import {
  Collection as CollectionIcon,
  Switch as SwitchIcon,
} from '@element-plus/icons-vue'

import type { UUID } from '@/types/api'

// ── 主题计划选择器 ──
// 这是一个通用组件，PracticePage 在两个场景使用：
//   1. 无计划时：大卡片模式，用户选择主题+天数，点「开始刷题」
//   2. 有计划切换时：紧凑模式（compact），用户在侧边抽屉选择新主题
//
// TopicPlanOption 是展平后的主题列表项，depth 用于缩进显示层级。

interface TopicPlanOption {
  id: UUID
  name: string
  depth: number         // 树层级深度，0 = 根节点
  path: string          // 完整路径，如「Java / 集合 / HashMap」
}

const props = withDefaults(defineProps<{
  topics: TopicPlanOption[]            // 展平后的可选主题列表
  selectedTopicId: UUID | ''           // 当前用户选中的主题 ID
  duration: number                     // 当前选中的天数
  durationOptions: number[]            // 可选天数列表 [5, 10, 15, 20, 25, 30]
  loading?: boolean                    // 主题列表加载中
  submitting?: boolean                 // 正在提交创建/切换计划
  currentTopicId?: UUID                // 当前存在计划的 topicId（用于显示「当前」标签）
  currentDuration?: number             // 当前计划的天数（用于判断是否需要「修改天数」按钮）
  title?: string                       // 标题
  subtitle?: string                    // 副标题（如「当前：Java」）
  compact?: boolean                    // 紧凑模式（侧边抽屉场景）
}>(), {
  loading: false,
  submitting: false,
  currentTopicId: undefined,
  currentDuration: undefined,
  title: '选择今天要刷的主题',
  subtitle: '',
  compact: false,
})

const emit = defineEmits<{
  'select-topic': [topicId: UUID]        // 用户点击某个主题
  'change-duration': [duration: number]  // 用户切换天数
  submit: []                             // 用户点击「开始刷题」/「切换主题」/「修改天数」
}>()

/** 选中的主题是否就是当前计划的主题 */
const isSameTopic = computed(() =>
  !!props.currentTopicId && props.selectedTopicId === props.currentTopicId,
)

/**
 * 提交按钮是否可用。
 * 必须选中主题；如果已选中当前主题且天数没变 → 禁用（没必要「切换」到同一个主题同一天数）。
 */
const canSubmit = computed(() => {
  if (!props.selectedTopicId) return false
  if (isSameTopic.value) {
    return props.duration !== props.currentDuration
  }
  return true
})

/**
 * 提交按钮文字。
 * 无计划时 → 「开始刷题」，已有同主题计划 → 「修改天数」，切换主题 → 「切换主题」。
 */
const actionText = computed(() => {
  if (!props.currentTopicId) return '开始刷题'
  return isSameTopic.value ? '修改天数' : '切换主题'
})

/**
 * 处理 Element Plus Radio Group 的天数变更事件。
 * emit value 可能是 string/number/boolean/undefined，统一转数字。
 */
function handleDurationChange(value: string | number | boolean | undefined) {
  emit('change-duration', Number(value))
}
</script>
