<script setup>
import { ref } from 'vue'
import { ChatDotRound, Promotion } from '@element-plus/icons-vue'
import { consultAi } from '../api'

const props = defineProps({
  days: {
    type: Number,
    default: 14
  }
})

const question = ref('')
const answer = ref(null)
const loading = ref(false)
const error = ref('')
const examples = [
  '我今天适合进行高强度运动吗？',
  '最近的睡眠和恢复情况怎么样？',
  '请根据最近记录给我一个作息建议。'
]

async function ask(preset) {
  const value = (preset || question.value).trim()
  if (!value || loading.value) return
  question.value = value
  loading.value = true
  error.value = ''
  try {
    answer.value = await consultAi({ question: value, days: props.days })
  } catch (requestError) {
    answer.value = null
    error.value = requestError.response?.data?.message || 'AI 服务暂时不可用，请检查本地配置。'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <section class="entry-panel ai-panel">
    <div class="panel-title">
      <div>
        <p class="eyebrow">智能顾问</p>
        <h2><ChatDotRound /> 基于健康记录咨询</h2>
      </div>
      <el-tag type="success" effect="plain">单轮咨询</el-tag>
    </div>
    <p class="panel-description">AI 会读取最近 14 天的看板摘要，只提供睡眠、运动和恢复方面的生活方式建议。</p>
    <div class="ai-examples">
      <button v-for="example in examples" :key="example" type="button" @click="ask(example)">
        {{ example }}
      </button>
    </div>
    <el-input
      v-model="question"
      type="textarea"
      :rows="3"
      maxlength="1000"
      show-word-limit
      resize="none"
      placeholder="例如：我这周应该如何安排运动？"
      @keydown.ctrl.enter.prevent="ask()"
    />
    <div class="ai-action-row">
      <span>问题和健康摘要会发送到已配置的 AI 服务</span>
      <el-button type="primary" :loading="loading" :icon="Promotion" @click="ask()">咨询</el-button>
    </div>
    <el-alert v-if="error" type="warning" :title="error" :closable="false" show-icon />
    <article v-if="answer" class="ai-answer">
      <div class="ai-answer-meta">
        <span>{{ answer.dataStartDate || '--' }} 至 {{ answer.dataEndDate || '--' }}</span>
        <span>{{ answer.recordCount }} 条记录 · {{ answer.provider }} / {{ answer.model }}</span>
      </div>
      <p class="ai-answer-text">{{ answer.answer }}</p>
      <small>{{ answer.disclaimer }}</small>
    </article>
  </section>
</template>
