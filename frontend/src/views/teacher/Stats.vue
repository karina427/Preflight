<script setup>
import { ref, onMounted, onBeforeUnmount, computed, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import * as echarts from 'echarts'
import { statsApi, submissionApi } from '../../api'

const route = useRoute()
const router = useRouter()
const assignmentId = route.params.id

const stats = ref(null)
const submissions = ref([])
const loading = ref(true)
const error = ref('')
const report = ref(null)
const reporting = ref(false)

const chartEl = ref(null)
let chart = null

const hasData = computed(() => stats.value && stats.value.submittedCount > 0)

function fmt(dt) {
  if (!dt) return ''
  return String(dt).replace('T', ' ').slice(0, 16)
}

async function load() {
  loading.value = true
  try {
    const [st, list] = await Promise.all([
      statsApi.assignmentStats(assignmentId),
      submissionApi.listLatest(assignmentId, { page: 1, size: 100 }),
    ])
    stats.value = st
    submissions.value = list.list || []
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
  // 等 DOM 渲染完成、容器有实际尺寸后再初始化图表，
  // 否则 ECharts 拿到 0 宽高会画出空白。
  await nextTick()
  await new Promise((r) => setTimeout(r, 60))
  renderChart()
}

function renderChart() {
  if (!chartEl.value || !stats.value) return
  if (!chart) {
    chart = echarts.init(chartEl.value)
  }
  const cs = stats.value.checkStats || []
  if (cs.length === 0) {
    return
  }
  // 横向条形：失败人数与通过人数
  // 注意：ECharts 的 y 轴从下往上绘制，所以要 reverse 让失败最多的排在最上面
  const ordered = cs.slice().reverse()
  const names = ordered.map((c) => (c.name.length > 14 ? c.name.slice(0, 13) + '…' : c.name))
  const fails = ordered.map((c) => c.failCount)
  const passes = ordered.map((c) => c.passCount)

  chart.setOption(
    {
      tooltip: {
        trigger: 'axis',
        axisPointer: { type: 'shadow' },
        formatter: (params) => {
          const c = ordered[params[0].dataIndex]
          if (!c) return ''
          return `<b>${c.name}</b><br/>失败 ${c.failCount} 人（${c.failRate}%）<br/>通过 ${c.passCount} 人`
        },
      },
      legend: {
        data: ['失败', '通过'],
        right: 8,
        top: 4,
        itemWidth: 10,
        itemHeight: 10,
        textStyle: { fontSize: 12, color: '#646a73' },
      },
      grid: { left: 8, right: 28, top: 34, bottom: 8, containLabel: true },
      xAxis: {
        type: 'value',
        minInterval: 1,
        axisLine: { show: false },
        axisTick: { show: false },
        axisLabel: { fontSize: 11, color: '#8f959e' },
        splitLine: { lineStyle: { color: '#f0f1f4' } },
      },
      yAxis: {
        type: 'category',
        data: names,
        axisLine: { show: false },
        axisTick: { show: false },
        axisLabel: { fontSize: 12, color: '#4e5969' },
      },
      series: [
        {
          name: '失败',
          type: 'bar',
          data: fails,
          barMaxWidth: 14,
          barGap: '20%',
          itemStyle: { color: '#d93025', borderRadius: [0, 3, 3, 0] },
          label: {
            show: true,
            position: 'right',
            fontSize: 11,
            color: '#8f959e',
            formatter: (p) => (p.value > 0 ? p.value : ''),
          },
        },
        {
          name: '通过',
          type: 'bar',
          data: passes,
          barMaxWidth: 14,
          itemStyle: { color: '#0f9d58', borderRadius: [0, 3, 3, 0] },
          label: {
            show: true,
            position: 'right',
            fontSize: 11,
            color: '#8f959e',
            formatter: (p) => (p.value > 0 ? p.value : ''),
          },
        },
      ],
    },
    true
  )
  chart.resize()
}

function onResize() {
  chart && chart.resize()
}

async function genReport() {
  reporting.value = true
  try {
    report.value = await statsApi.report(assignmentId)
  } catch (e) {
    error.value = e.message
  } finally {
    reporting.value = false
  }
}

async function regrade(s) {
  try {
    await submissionApi.regrade(s.submissionId)
    await load()
  } catch (e) {
    error.value = e.message
  }
}

onMounted(async () => {
  await load()
  window.addEventListener('resize', onResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  chart && chart.dispose()
  chart = null
})
</script>

<template>
  <div class="wrap">
    <div class="back"><a @click="router.back()">← 返回</a></div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="loading" class="empty">加载中…</div>

    <template v-else-if="stats">
      <div class="row row-between mb-16 wrap-flex">
        <div>
          <h1 class="page-title">{{ stats.assignmentTitle }}</h1>
          <p class="text-dim text-sm" style="margin: 4px 0 0">
            {{ stats.courseName }} · 全班提交与卡点分布
          </p>
        </div>
        <button class="btn btn-primary" :disabled="reporting" @click="genReport">
          <span v-if="reporting" class="spinner"></span>
          <span v-else>生成课后建议</span>
        </button>
      </div>

      <!-- 概览卡片 -->
      <div class="kpi-grid">
        <div class="panel kpi">
          <div class="kpi-num">{{ stats.submittedCount }}<span class="kpi-unit">/{{ stats.totalStudents }}</span></div>
          <div class="kpi-label">已提交人数</div>
        </div>
        <div class="panel kpi">
          <div class="kpi-num">{{ stats.avgScore }}</div>
          <div class="kpi-label">平均分</div>
        </div>
        <div class="panel kpi">
          <div class="kpi-num" :class="stats.passRate >= 60 ? 'c-pass' : 'c-fail'">{{ stats.passRate }}%</div>
          <div class="kpi-label">及格率</div>
        </div>
        <div class="panel kpi">
          <div class="kpi-num" :class="stats.notSubmitted.length > 0 ? 'c-warn' : 'c-pass'">
            {{ stats.notSubmitted.length }}
          </div>
          <div class="kpi-label">未提交</div>
        </div>
      </div>

      <!-- 教学提示 -->
      <div class="panel teaching">
        <div class="teach-label">下节课的建议</div>
        <div class="teach-text">{{ stats.teachingHint }}</div>
      </div>

      <!-- 分布图 -->
      <div class="panel" v-if="hasData">
        <div class="panel-head">
          <h2 class="panel-title">每项检查的全班通过情况</h2>
          <span class="text-xs text-dim">按失败人数排序</span>
        </div>
        <div ref="chartEl" class="chart"></div>
      </div>

      <div v-else class="panel empty">还没有学生提交，等第一份提交后这里会出现分布图</div>

      <!-- 失败明细表 -->
      <div class="panel" v-if="hasData">
        <div class="panel-head">
          <h2 class="panel-title">逐项明细</h2>
        </div>
        <table class="table">
          <thead>
            <tr>
              <th>检查项</th>
              <th>通过</th>
              <th>失败</th>
              <th>建议改进</th>
              <th>跳过</th>
              <th>失败率</th>
              <th>平均耗时</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="c in stats.checkStats" :key="c.key">
              <td style="font-weight: 500">{{ c.name }}</td>
              <td class="mono c-pass">{{ c.passCount }}</td>
              <td class="mono" :class="{ 'c-fail': c.failCount > 0 }">{{ c.failCount }}</td>
              <td class="mono">{{ c.warnCount }}</td>
              <td class="mono text-dim">{{ c.skipCount }}</td>
              <td>
                <div class="rate-cell">
                  <div class="rate-bar">
                    <div class="rate-fill" :style="{ width: c.failRate + '%' }"></div>
                  </div>
                  <span class="mono text-sm">{{ c.failRate }}%</span>
                </div>
              </td>
              <td class="mono text-sm text-dim">{{ c.avgDurationMs }}ms</td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- 未提交名单 -->
      <div class="panel" v-if="stats.notSubmitted.length > 0">
        <div class="panel-head">
          <h2 class="panel-title">未提交名单（{{ stats.notSubmitted.length }} 人）</h2>
        </div>
        <div class="not-sub">
          <span v-for="s in stats.notSubmitted" :key="s.studentNo" class="not-chip">
            {{ s.name }} <em class="mono">{{ s.studentNo }}</em>
          </span>
        </div>
      </div>

      <!-- 课后建议 -->
      <div class="panel" v-if="report">
        <div class="panel-head">
          <h2 class="panel-title">课后复习建议</h2>
          <span class="tag tag-plain">{{ report.mode === 'ai' ? 'AI 生成' : '规则生成' }}</span>
        </div>
        <div class="panel-pad">
          <p class="report-summary">{{ report.summary }}</p>
          <div class="focus-list">
            <div v-for="f in report.focusPoints" :key="f.order" class="focus-item">
              <span class="focus-idx">{{ f.order }}</span>
              <div>
                <div class="focus-title">{{ f.title }}</div>
                <div class="text-sm text-dim">{{ f.evidence }}</div>
                <div class="focus-sug">{{ f.suggestion }}</div>
              </div>
            </div>
          </div>
        </div>
      </div>

      <!-- 提交列表 -->
      <div class="panel">
        <div class="panel-head">
          <h2 class="panel-title">提交明细</h2>
          <span class="text-xs text-dim">每人显示最新一次</span>
        </div>
        <table class="table">
          <thead>
            <tr>
              <th>学号</th>
              <th>姓名</th>
              <th>状态</th>
              <th>得分</th>
              <th>提交次数</th>
              <th>提交时间</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="s in submissions" :key="s.submissionId">
              <td class="mono">{{ s.studentNo }}</td>
              <td>{{ s.studentName }}</td>
              <td>
                <span :class="['tag', s.status === 'DONE' ? 'tag-pass' : s.status === 'FAILED' ? 'tag-fail' : 'tag-plain']">
                  {{ { DONE: '已完成', FAILED: '失败', QUEUED: '排队中', RUNNING: '执行中' }[s.status] || s.status }}
                </span>
              </td>
              <td class="mono" style="font-weight: 600">{{ s.score ?? '—' }}</td>
              <td class="mono text-dim">{{ s.submitCount }}</td>
              <td class="text-sm text-dim">{{ fmt(s.submittedAt) }}</td>
              <td style="text-align: right">
                <button class="btn btn-sm" @click="regrade(s)">重跑</button>
              </td>
            </tr>
          </tbody>
        </table>
        <div v-if="submissions.length === 0" class="empty">还没有提交</div>
      </div>
    </template>
  </div>
</template>

<style scoped>
.back { margin-bottom: 14px; font-size: 13.5px; }
.back a { cursor: pointer; color: var(--text-2); }
.back a:hover { color: var(--primary); text-decoration: none; }
.page-title { font-size: 20px; margin: 0; font-weight: 650; }

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
  margin-bottom: 16px;
}
.kpi { padding: 16px 18px; }
.kpi-num {
  font-size: 26px;
  font-weight: 700;
  font-family: var(--mono);
  line-height: 1.2;
  letter-spacing: -0.5px;
}
.kpi-unit { font-size: 15px; color: var(--text-3); font-weight: 500; }
.kpi-label { font-size: 12.5px; color: var(--text-3); margin-top: 3px; }
.c-pass { color: var(--pass); }
.c-fail { color: var(--fail); }
.c-warn { color: var(--warn); }

.teaching {
  padding: 16px 20px;
  border-left: 4px solid var(--primary);
  background: var(--primary-light);
  margin-bottom: 16px;
}
.teach-label {
  font-size: 11.5px;
  font-weight: 600;
  color: var(--primary);
  letter-spacing: 0.5px;
  margin-bottom: 5px;
}
.teach-text { font-size: 14px; color: #23306b; line-height: 1.65; }

.chart { width: 100%; height: 320px; padding: 8px 12px 12px; }

.rate-cell { display: flex; align-items: center; gap: 9px; }
.rate-bar {
  width: 68px;
  height: 5px;
  background: var(--border-2);
  border-radius: 3px;
  overflow: hidden;
}
.rate-fill { height: 100%; background: var(--fail); border-radius: 3px; }

.not-sub { padding: 14px 18px; display: flex; flex-wrap: wrap; gap: 8px; }
.not-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 11px;
  font-size: 13px;
  background: var(--warn-bg);
  color: #8a5a12;
  border-radius: 6px;
}
.not-chip em { font-style: normal; font-size: 11.5px; opacity: 0.72; }

.report-summary {
  margin: 0 0 16px;
  font-size: 14px;
  line-height: 1.7;
  color: var(--text-2);
  padding: 12px 14px;
  background: #fafbfc;
  border-radius: 8px;
  border: 1px solid var(--border-2);
}
.focus-list { display: flex; flex-direction: column; gap: 14px; }
.focus-item { display: flex; gap: 11px; }
.focus-idx {
  flex: 0 0 22px;
  height: 22px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--primary);
  color: #fff;
  font-size: 12px;
  font-weight: 600;
  border-radius: 50%;
}
.focus-title { font-size: 14px; font-weight: 600; margin-bottom: 2px; }
.focus-sug { font-size: 13px; color: var(--text-2); margin-top: 3px; }

@media (max-width: 720px) {
  .kpi-grid { grid-template-columns: repeat(2, 1fr); }
  .chart { height: 260px; }
}
</style>
