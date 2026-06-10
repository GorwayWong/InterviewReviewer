<template>
  <!-- 统一定制其内部所有 Element Plus 组件的默认行为 -->
  <el-config-provider :message="{ max: 3 }">
    <!-- 根据当前url渲染当前页面 -->
    <router-view />
  </el-config-provider>
</template>
