<script setup>
import { ref } from 'vue'
import { Document, Upload } from '@element-plus/icons-vue'
import { importWearableData } from '../api'

const emit = defineEmits(['imported'])
const inputRef = ref()
const importing = ref(false)
const progress = ref(0)
const result = ref(null)
const error = ref('')

function openFilePicker() {
  inputRef.value?.click()
}

async function handleFileChange(event) {
  const file = event.target.files?.[0]
  event.target.value = ''
  if (!file) return

  const lowerName = file.name.toLowerCase()
  if (!lowerName.endsWith('.csv') && !lowerName.endsWith('.json')) {
    error.value = '仅支持 CSV 或 JSON 文件。'
    result.value = null
    return
  }

  importing.value = true
  progress.value = 0
  result.value = null
  error.value = ''
  try {
    result.value = await importWearableData(file, (event) => {
      if (event.total) progress.value = Math.round((event.loaded / event.total) * 100)
    })
    emit('imported')
  } catch (requestError) {
    error.value = requestError.response?.data?.message || '导入失败，请检查文件格式。'
  } finally {
    importing.value = false
  }
}
</script>

<template>
  <section class="entry-panel import-panel">
    <div class="panel-title">
      <div>
        <p class="eyebrow">数据接入</p>
        <h2><Document /><span>导入手环文件</span></h2>
      </div>
      <el-tag type="info" effect="plain">CSV / JSON</el-tag>
    </div>
    <p class="panel-description">使用标准字段导入每日睡眠、心率、步数和运动数据；原始文件不会长期保存。</p>
    <input
      ref="inputRef"
      class="file-input"
      type="file"
      accept=".csv,.json,text/csv,application/json"
      @change="handleFileChange"
    />
    <el-button :loading="importing" :icon="Upload" plain @click="openFilePicker">选择文件导入</el-button>
    <el-progress v-if="importing" :percentage="progress" />
    <el-alert v-if="error" type="warning" :title="error" :closable="false" show-icon />
    <div v-if="result" class="import-result">
      <strong>{{ result.fileName }}</strong>
      <span>新增 {{ result.imported }} 条 · 更新 {{ result.updated }} 条 · 跳过 {{ result.skipped }} 条</span>
      <ul v-if="result.errors?.length" class="import-issues">
        <li v-for="issue in result.errors" :key="`${issue.row}-${issue.field}-${issue.message}`">
          第 {{ issue.row }} 行：{{ issue.field }}，{{ issue.message }}
        </li>
      </ul>
      <ul v-if="result.warnings?.length" class="import-issues warning-list">
        <li v-for="warning in result.warnings" :key="warning">{{ warning }}</li>
      </ul>
    </div>
  </section>
</template>
