<script setup>
import { ref, onMounted, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { submissionApi, statsApi } from '../../api'

const route = useRoute()
const router = useRouter()
const subId = route.params.id

const data = ref(null)
const loading = ref(true)
const error = ref('')
const explaining = ref({})
const advice = ref({})

const scoreClass = computed(() => {
  const s = data.value?.score
  if (s == null) return ''
  return s >= 80 ? 'ok' : s >= 60 ? 'mid' : 'bad'
})

const summary = computed(() => {
  if (!data.value) return null
  const rs = data.value.results || []
  const cnt = (st) => rs.filter((r) => r.status === st).length
  return {
    pass: cnt('pass'),
    fail: cnt('fail'),
    warn: cnt('warn'),
    skipped: cnt('skipped'),
    total: rs.length,
  }
})

const firstFail = computed(() => {
  const rs = data.value?.results || []
  const f = rs.find((r) => r.status === 'fail')
  return f || rs.find((r) => r.status === 'warn') || null
})

const iconOf = (s) => ({ pass: '✓', fail: '✕', warn: '!', skipped: '—' }[s] || '?')
const labelOf = (s) => ({ pass: '通过', fail: '未通过', warn: '建议改进', skipped: '跳过' }[s] || s)

const expanded = ref({})

function toggle(id) {
  expanded.value[id] = !expanded.value[id]
}

async function load() {
  loading.value = true
  try {
    data.value = await submissionApi.results(subId)
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function explain(r) {
  explaining.value[r.id] = true
  try {
    const res = await statsApi.explain(r.id)
    advice.value[r.id] = res.advice
  } catch (e) {
    advice.value[r.id] = ['获取建议失败：' + e.message]
  } finally {
    explaining.value[r.id] = false
  }
}

function fmt(dt) {
  if (!dt) return ''
  return String(dt).replace('T', ' ').slice(0, 19)
}

onMounted(load)
</script>

<template>
  <div class="wrap">
    <div class="back">
      <a @click="router.back()">← 返回</a>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="loading" class="empty">加载中…</div>

    <template v-else-if="data">
      <!-- 总览 -->
      <div class="panel score-panel">
        <div class="score-left">
          <div class="score-num" :class="scoreClass">{{ data.score ?? '—' }}</div>
          <div class="score-label">总分</div>
        </div>
        <div class="score-mid">
          <div class="score-title">
            <template v-if="data.status === 'DONE'">
              <span v-if="data.score >= 80">做得不错，可以交了</span>
              <span v-else-if="data.score >= 60">还差点，建议先修掉红色的</span>
              <span v-else>问题比较多，逐条改完再交</span>
            </template>
            <span v-else-if="data.status === 'FAILED'">检查未能执行</span>
            <span v-else>检查进行中…</span>
          </div>
          <div class="score-sub text-sm text-dim" v-if="summary">
            共 {{ summary.total }} 条：
            <b class="c-pass">{{ summary.pass }} 通过</b>
            <span v-if="summary.fail"> · <b class="c-fail">{{ summary.fail }} 未通过</b></span>
            <span v-if="summary.warn"> · <b class="c-warn">{{ summary.warn }} 建议改进</b></span>
            <span v-if="summary.skipped"> · <b class="c-skip">{{ summary.skipped }} 跳过</b></span>
          </div>
          <div class="text-xs text-dim mt-8" v-if="data.errorMessage">{{ data.errorMessage }}</div>
        </div>
        <div class="score-right">
          <div class="pass-ring" v-if="data.totalErrorChecks">
            <div class="mono" style="font-size: 17px; font-weight: 700">
              {{ data.passedCount }}/{{ data.totalErrorChecks }}
            </div>
            <div class="text-xs text-dim">必过项</div>
          </div>
        </div>
      </div>

      <!-- 最该先修的那条 -->
      <div v-if="firstFail" class="panel first-fail">
        <div class="ff-label">先修这条</div>
        <div class="ff-name">{{ firstFail.name }}</div>
        <div v-if="firstFail.hint" class="ff-hint">{{ firstFail.hint }}</div>
      </div>

      <!-- 逐条结果 -->
      <div class="panel">
        <div class="panel-head">
          <h2 class="panel-title">逐条检查结果</h2>
        </div>
        <div>
          <div v-for="r in data.results" :key="r.id" class="check-card">
            <div :class="['check-icon', r.status]">{{ iconOf(r.status) }}</div>
            <div class="check-body">
              <div class="row row-between wrap-flex" style="gap: 8px">
                <div class="check-name">{{ r.name }}</div>
                <span :class="['tag', 'tag-' + (r.status === 'skipped' ? 'skip' : r.status)]">
                  {{ labelOf(r.status) }}
                </span>
              </div>
              <div class="check-meta">
                <span class="mono">{{ r.type }}</span>
                <span>{{ r.severity === 'error' ? '必过项' : '建议项' }}</span>
                <span v-if="r.durationMs">{{ r.durationMs }}ms</span>
              </div>

              <div v-if="r.hint" class="check-hint">{{ r.hint }}</div>

              <template v-if="r.status !== 'pass'">
                <div class="row mt-8" style="gap: 8px">
                  <button
                    v-if="r.outputSummary"
                    class="btn btn-sm"
                    @click="toggle(r.id)"
                  >
                    {{ expanded[r.id] ? '收起详情' : '查看输出' }}
                  </button>
                  <button
                    v-if="r.status === 'fail'"
                    class="btn btn-sm"
                    :disabled="explaining[r.id]"
                    @click="explain(r)"
                  >
                    <span v-if="explaining[r.id]" class="spinner spinner-dark"></span>
                    <span v-else>给我修复建议</span>
                  </button>
                </div>

                <div v-if="expanded[r.id] && r.outputSummary" class="check-output">{{ r.outputSummary }}</div>

                <div v-if="advice[r.id]" class="advice-box">
                  <div class="advice-title">修复建议</div>
                  <ul>
                    <li v-for="(a, i) in advice[r.id]" :key="i">{{ a }}</li>
                  </ul>
                </div>
              </template>
            </div>
          </div>

          <div v-if="!data.results || data.results.length === 0" class="empty">暂无检查结果</div>
        </div>
      </div>
    </template>
  </div>
</template>

<style scoped>
.back { margin-bottom: 14px; font-size: 13.5px; }
.back a { cursor: pointer; color: var(--text-2); }
.back a:hover { color: var(--primary); text-decoration: none; }

.score-panel {
  display: flex;
  align-items: center;
  gap: 22px;
  padding: 22px 24px;
}
.score-left { text-align: center; min-width: 78px; }
.score-num {
  font-size: 40px;
  font-weight: 750;
  line-height: 1.1;
  font-family: var(--mono);
  letter-spacing: -1px;
}
.score-num.ok { color: var(--pass); }
.score-num.mid { color: var(--warn); }
.score-num.bad { color: var(--fail); }
.score-label { font-size: 12px; color: var(--text-3); margin-top: 2px; }
.score-mid { flex: 1; min-width: 0; }
.score-title { font-size: 16.5px; font-weight: 600; margin-bottom: 4px; }
.c-pass { color: var(--pass); font-weight: 600; }
.c-fail { color: var(--fail); font-weight: 600; }
.c-warn { color: var(--warn); font-weight: 600; }
.c-skip { color: var(--skip); font-weight: 600; }
.score-right { text-align: center; }
.pass-ring {
  padding: 12px 16px;
  border: 1.5px solid var(--border);
  border-radius: 10px;
  background: #fafbfc;
}

.first-fail {
  padding: 16px 20px;
  border-left: 4px solid var(--fail);
  background: var(--fail-bg);
}
.ff-label {
  font-size: 11.5px;
  font-weight: 600;
  color: var(--fail);
  letter-spacing: 0.5px;
  margin-bottom: 4px;
}
.ff-name { font-size: 15.5px; font-weight: 600; }
.ff-hint { font-size: 13px; color: #8a2b22; margin-top: 5px; }

.advice-box {
  margin-top: 10px;
  padding: 12px 14px;
  background: #f7f8fa;
  border-radius: 8px;
  border: 1px solid var(--border-2);
}
.advice-title { font-size: 12.5px; font-weight: 600; color: var(--text-2); margin-bottom: 6px; }
.advice-box ul { margin: 0; padding-left: 18px; }
.advice-box li { font-size: 13px; color: var(--text-2); line-height: 1.7; }

@media (max-width: 640px) {
  .score-panel { gap: 14px; padding: 18px 16px; flex-wrap: wrap; }
  .score-num { font-size: 32px; }
  .score-ring { display: none; }
}
</style>
