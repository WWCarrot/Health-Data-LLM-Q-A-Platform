<script setup>
import { computed, ref } from 'vue'
import { Document, Upload } from '@element-plus/icons-vue'
import { importWearableData } from '../api'
import csvTemplateUrl from '../../../docs/wearable-data-template.csv?url'
import jsonTemplateUrl from '../../../docs/wearable-data-template.json?url'

defineProps({ days: { type: Number, default: 14 } })
const emit = defineEmits(['imported'])
const inputRef = ref()
const importing = ref(false)
const progress = ref(0)
const result = ref(null)
const error = ref('')
const importSummary = computed(() => {
  if (!result.value) return null
  const successful = result.value.imported + result.value.updated
  if (!successful) {
    return { type: 'warning', title: '没有记录写入', description: '请查看错误或警告：可能所有行无效，或已有更高优先级的数据。' }
  }
  if (result.value.skipped > 0 || result.value.errors?.length) {
    return { type: 'warning', title: '部分导入成功', description: `已写入 ${successful} 个日期，其余问题见下方明细。` }
  }
  return { type: 'success', title: '导入成功', description: `已写入 ${successful} 个日期；如有字段或重复日期警告，请继续核对。` }
})

function openFilePicker() {
  if (importing.value) return
  inputRef.value?.click()
}

async function handleFileChange(event) {
  const file = event.target.files?.[0]
  event.target.value = ''
  if (!file || importing.value) return

  const lowerName = file.name.toLowerCase()
  if (!lowerName.endsWith('.csv') && !lowerName.endsWith('.json')) {
    error.value = '仅支持 CSV 或 JSON 文件。'
    result.value = null
    return
  }
  if (file.size > 10 * 1024 * 1024) {
    error.value = '文件大小不能超过 10 MB。'
    result.value = null
    return
  }

  importing.value = true
  progress.value = 0
  result.value = null
  error.value = ''
  try {
    result.value = await importWearableData(file, (event) => {
      if (event.total) progress.value = Math.min(100, Math.round((event.loaded / event.total) * 100))
    })
    if (result.value.imported + result.value.updated > 0) emit('imported')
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
    <p class="panel-description">当前看板为最近 {{ days }} 天，请修改模板日期为范围内的日期。再次导入同日会覆盖整条手环记录，包括缺失指标。</p>
    <div class="import-template-links">
      <a :href="csvTemplateUrl" download="wearable-data-template.csv">下载 CSV 模板</a>
      <a :href="jsonTemplateUrl" download="wearable-data-template.json">下载 JSON 模板</a>
    </div>
    <input
      ref="inputRef"
      class="file-input"
      type="file"
      accept=".csv,.json,text/csv,application/json"
      @change="handleFileChange"
    />
    <el-button :loading="importing" :icon="Upload" plain @click="openFilePicker">选择文件导入</el-button>
    <el-progress v-if="importing" :percentage="progress" />
    <p v-if="importing" class="panel-description">{{ progress === 100 ? '上传完成，正在等待服务器解析与入库结果…' : '文件上传中…' }}</p>
    <el-alert v-if="error" type="warning" :title="error" :closable="false" show-icon />
    <div v-if="result" class="import-result">
      <el-alert :title="importSummary.title" :description="importSummary.description" :type="importSummary.type" :closable="false" show-icon />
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
