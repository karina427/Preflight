<script setup>
import { ref, onMounted, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { assignmentApi, submissionApi, specApi } from '../../api'

const route = useRoute()
const router = useRouter()
const assignmentId = route.params.id

const assignment = ref(null)
const spec = ref(null)
const history = ref([])
const loading = ref(true)
const error = ref('')

const file = ref(null)
const uploading = ref(false)
const uploadPct = ref(0)
const checking = ref(false)
const progress = ref({ current: 0, total: 0, currentCheckName: '' })
const currentSubId = ref(null)

const dragOver = ref(false)

function fmt(dt) {
  if (!dt) return ''
  return String(dt).replace('T', ' ').slice(0, 16)
}

const dueInfo = computed(() => {
  const a = assignment.value
  if (!a || !a.dueAt) return null
  const due = new Date(String(a.dueAt).replace(' ', 'T'))
  const now = new Date()
  const diff = due - now
  if (diff < 0) {
    return { overdue: true, text: '已截止（' + fmt(a.dueAt) + '）' + (a.allowLate ? '，允许迟交' : '，不接受迟交') }
  }
  const h = Math.floor(diff / 3600000)
  return { overdue: false, text: h < 24 ? `还剩 ${h} 小时` : `还剩 ${Math.floor(h / 24)} 天`, dueText: fmt(a.dueAt) }
})

const canSubmit = computed(() => !uploading.value && !checking.value && assignment.value?.currentSpec)

async function load() {
  loading.value = true
  try {
    assignment.value = await assignmentApi.detail(assignmentId)
    history.value = await submissionApi.mySubmissions(assignmentId)
    if (assignment.value.currentSpec) {
      try {
        spec.value = await specApi.detail(assignment.value.currentSpec.id)
      } catch {
        spec.value = null
      }
    }
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

function pick(e) {
  const f = e.target.files && e.target.files[0]
  if (f) acceptFile(f)
}

function onDrop(e) {
  dragOver.value = false
  const f = e.dataTransfer.files && e.dataTransfer.files[0]
  if (f) acceptFile(f)
}

function acceptFile(f) {
  error.value = ''
  if (!f.name.toLowerCase().endsWith('.zip')) {
    error.value = '只接受 .zip 压缩包'
    return
  }
  const maxMb = assignment.value?.maxSizeMb || 20
  if (f.size > maxMb * 1024 * 1024) {
    error.value = `文件超过 ${maxMb}MB 上限`
    return
  }
  file.value = f
}

async function doUpload() {
  if (!file.value) return
  error.value = ''
  uploading.value = true
  uploadPct.value = 0
  try {
    const r = await submissionApi.upload(assignmentId, file.value, (e) => {
      if (e.total) uploadPct.value = Math.round((e.loaded / e.total) * 100)
    })
    currentSubId.value = r.submissionId
    uploading.value = false
    await poll(r.submissionId)
  } catch (e) {
    error.value = e.message
    uploading.value = false
  }
}

async function poll(subId) {
  checking.value = true
  progress.value = { current: 0, total: 0, currentCheckName: '排队中' }
  let tries = 0
  while (tries < 150) {
    tries++
    try {
      const s = await submissionApi.status(subId)
      progress.value = s.progress || progress.value
      if (s.status === 'DONE' || s.status === 'FAILED') {
        checking.value = false
        if (s.status === 'FAILED' && s.errorMessage) {
          error.value = s.errorMessage
        }
        router.push(`/student/submission/${subId}`)
        return
      }
    } catch (e) {
      // 网络抖动继续轮询
    }
    await new Promise((r) => setTimeout(r, 2000))
  }
  checking.value = false
  error.value = '检查时间较长，请稍后到历史记录中查看结果'
}

function openResult(s) {
  router.push(`/student/submission/${s.id}`)
}

onMounted(load)
</script>

<template>
  <div class="wrap">
    <div class="back">
      <a @click="router.push(`/student/course/${assignment?.courseId}`)">← 返回课程</a>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="loading" class="empty">加载中…</div>

    <template v-else-if="assignment">
      <div class="panel panel-pad">
        <h1 class="a-title">{{ assignment.title }}</h1>
        <div class="row wrap-flex text-sm text-dim mt-8" style="gap: 14px">
          <span v-if="dueInfo" :class="{ overdue: dueInfo.overdue }">{{ dueInfo.text }}</span>
          <span v-if="assignment.maxSizeMb">单个 zip 不超过 {{ assignment.maxSizeMb }}MB</span>
          <span v-if="assignment.currentSpec">
            验收清单 v{{ assignment.currentSpec.version }} · {{ assignment.currentSpec.checkCount }} 条
          </span>
        </div>
        <p v-if="assignment.description" class="desc">{{ assignment.description }}</p>
      </div>

      <!-- 清单预览 -->
      <div v-if="spec" class="panel">
        <div class="panel-head">
          <h2 class="panel-title">这次会检查什么</h2>
          <span class="text-xs text-dim">共 {{ spec.checkCount }} 条</span>
        </div>
        <div class="checks-preview">
          <div v-for="(c, i) in spec.parsed.checks" :key="c.key" class="check-row">
            <span class="idx">{{ i + 1 }}</span>
            <span class="grow">
              {{ c.name }}
              <code class="type-badge">{{ c.type }}</code>
            </span>
            <span :class="['tag', c.severity === 'error' ? 'tag-fail' : 'tag-warn']">
              {{ c.severity === 'error' ? '必须通过' : '建议改进' }}
            </span>
          </div>
        </div>
      </div>

      <!-- 上传区 -->
      <div v-if="!assignment.currentSpec" class="panel empty">
        老师还没发布验收清单，稍后再来
      </div>

      <div v-else class="panel">
        <div class="panel-head">
          <h2 class="panel-title">提交作业</h2>
        </div>
        <div class="panel-pad">
          <div
            v-if="!checking"
            :class="['drop', { over: dragOver, has: file }]"
            @dragover.prevent="dragOver = true"
            @dragleave.prevent="dragOver = false"
            @drop.prevent="onDrop"
            @click="$refs.fp.click()"
          >
            <input ref="fp" type="file" accept=".zip" hidden @change="pick" />
            <template v-if="file">
              <div class="file-name">{{ file.name }}</div>
              <div class="text-xs text-dim">{{ (file.size / 1024 / 1024).toFixed(2) }} MB · 点击可重新选择</div>
            </template>
            <template v-else>
              <div class="drop-icon">📦</div>
              <div class="drop-title">点击选择 或 拖入 zip 压缩包</div>
              <div class="text-xs text-dim mt-8">把整个工程目录压成 zip，不要包含 node_modules / target</div>
            </template>
          </div>

          <div v-if="uploading" class="mt-16">
            <div class="row row-between text-sm text-dim mb-8">
              <span>{{ uploadPct < 100 ? '上传中' : '正在解压校验' }}</span>
              <span class="mono">{{ uploadPct }}%</span>
            </div>
            <div class="progress">
              <div class="progress-bar" :style="{ width: uploadPct + '%' }"></div>
            </div>
          </div>

          <div v-if="checking" class="mt-16">
            <div class="row row-between text-sm mb-8">
              <span class="row" style="gap: 7px">
                <span class="dot dot-run"></span>
                <span>正在执行 {{ progress.currentCheckName || '检查' }}</span>
              </span>
              <span class="mono text-dim">{{ progress.current }}/{{ progress.total }}</span>
            </div>
            <div class="progress">
              <div
                class="progress-bar"
                :style="{ width: (progress.total ? (progress.current / progress.total) * 100 : 5) + '%' }"
              ></div>
            </div>
          </div>

          <button
            v-if="!checking"
            class="btn btn-primary btn-block btn-lg mt-16"
            :disabled="!file || !canSubmit"
            @click="doUpload"
          >
            <span v-if="uploading" class="spinner"></span>
            <span v-else>提交并检查</span>
          </button>
        </div>
      </div>

      <!-- 历史 -->
      <div v-if="history.length" class="panel">
        <div class="panel-head">
          <h2 class="panel-title">我的提交记录</h2>
          <span class="text-xs text-dim">{{ history.length }} 次</span>
        </div>
        <table class="table">
          <thead>
            <tr>
              <th>提交时间</th>
              <th>状态</th>
              <th>得分</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="s in history" :key="s.id">
              <td class="mono text-sm">{{ fmt(s.submittedAt) }}</td>
              <td>
                <span :class="['tag', s.status === 'DONE' ? 'tag-pass' : s.status === 'FAILED' ? 'tag-fail' : 'tag-plain']">
                  {{ { DONE: '已完成', FAILED: '失败', QUEUED: '排队中', RUNNING: '执行中' }[s.status] || s.status }}
                </span>
              </td>
              <td class="mono">{{ s.score ?? '—' }}</td>
              <td style="text-align: right">
                <button class="btn btn-sm" @click="openResult(s)">查看报告</button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>
  </div>
</template>

<style scoped>
.back { margin-bottom: 14px; font-size: 13.5px; }
.back a { cursor: pointer; color: var(--text-2); }
.back a:hover { color: var(--primary); text-decoration: none; }
.a-title { font-size: 19px; margin: 0 0 8px; font-weight: 650; }
.overdue { color: var(--fail); }
.desc {
  margin: 14px 0 0;
  font-size: 13.5px;
  color: var(--text-2);
  line-height: 1.7;
  white-space: pre-wrap;
}

.checks-preview { padding: 6px 0; }
.check-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 22px;
  font-size: 13.5px;
}
.check-row:hover { background: #fafbfc; }
.idx {
  width: 20px;
  font-size: 12px;
  color: var(--text-3);
  font-family: var(--mono);
}
.type-badge {
  font-family: var(--mono);
  font-size: 11px;
  color: var(--text-3);
  background: var(--border-2);
  padding: 1px 5px;
  border-radius: 4px;
  margin-left: 6px;
}

.drop {
  border: 1.5px dashed #c9cdd4;
  border-radius: 10px;
  padding: 34px 20px;
  text-align: center;
  cursor: pointer;
  transition: all 0.15s;
  background: #fcfcfd;
}
.drop:hover, .drop.over {
  border-color: var(--primary);
  background: var(--primary-light);
}
.drop.has {
  border-style: solid;
  border-color: var(--pass);
  background: var(--pass-bg);
  padding: 22px 20px;
}
.drop-icon { font-size: 30px; margin-bottom: 8px; }
.drop-title { font-size: 14px; font-weight: 500; color: var(--text); }
.file-name { font-family: var(--mono); font-size: 14px; font-weight: 600; color: var(--pass); margin-bottom: 3px; }
</style>
