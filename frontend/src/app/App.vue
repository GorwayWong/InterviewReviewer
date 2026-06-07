<template>
  <el-config-provider :message="{ max: 3 }">
    <router-view />
  </el-config-provider>
</template>
