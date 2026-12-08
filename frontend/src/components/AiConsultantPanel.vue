<script setup>
import { ref } from 'vue'
import { ChatDotRound, Promotion } from '@element-plus/icons-vue'
import { consultAi } from '../api'

const props = defineProps({
  days: {
    type: Number,
    default: 14
  },
  disabled: {
    type: Boolean,
    default: false
  }
})

const question = ref('')
const answer = ref(null)
const answerDays = ref(null)
const loading = ref(false)
const error = ref('')
const examples = [
  '我今天适合高强度运动吗？',
  '最近睡眠恢复如何？',
  '给我一个作息建议。'
]

async function ask(preset) {
  const value = (preset || question.value).trim()
  if (!value || loading.value || props.disabled) return
  const requestDays = props.days
  question.value = value
  loading.value = true
  error.value = ''
  answer.value = null
  answerDays.value = null
  try {
    answer.value = await consultAi({ question: value, days: requestDays })
    answerDays.value = requestDays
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
        <h2><ChatDotRound /><span>基于健康记录咨询</span></h2>
      </div>
      <el-tag type="success" effect="plain">单轮咨询</el-tag>
    </div>
    <p class="panel-description">AI 会读取最近 {{ days }} 天的看板数据，只提供睡眠、运动和恢复方面的生活方式建议。查询天数与当前看板一致。</p>
    <div class="ai-examples">
      <button v-for="example in examples" :key="example" type="button" :disabled="loading || disabled" @click="ask(example)">
        {{ example }}
      </button>
    </div>
    <el-input
      v-model="question"
      :disabled="loading || disabled"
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
      <el-button type="primary" :loading="loading" :disabled="disabled" :icon="Promotion" @click="ask()">咨询</el-button>
    </div>
    <el-alert v-if="error" type="warning" :title="error" :closable="false" show-icon />
    <article v-if="answer" class="ai-answer">
      <div class="ai-answer-meta">
        <span>本次查询最近 {{ answerDays }} 天</span>
        <span>{{ answer.dataStartDate || '--' }} 至 {{ answer.dataEndDate || '--' }}</span>
        <span>{{ answer.recordCount }} 条记录 · {{ answer.provider }} / {{ answer.model }}</span>
      </div>
      <p v-if="answerDays !== days" class="panel-description">此回答保留提交时的数据范围；当前看板已切换范围。</p>
      <p class="ai-answer-text">{{ answer.answer }}</p>
      <small>{{ answer.disclaimer }}</small>
    </article>
  </section>
</template>
