<script setup>
import { ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { courseApi, assignmentApi } from '../../api'

const route = useRoute()
const router = useRouter()
const courseId = route.params.id

const course = ref(null)
const assignments = ref([])
const loading = ref(true)
const error = ref('')

function fmt(dt) {
  if (!dt) return null
  return String(dt).replace('T', ' ').slice(0, 16)
}

function dueState(a) {
  if (!a.dueAt) return { text: '无截止', cls: 'tag-plain' }
  const due = new Date(String(a.dueAt).replace(' ', 'T'))
  const now = new Date()
  if (due < now) return { text: '已截止 ' + fmt(a.dueAt), cls: 'tag-fail' }
  const diff = due - now
  const days = Math.floor(diff / 86400000)
  if (days <= 1) return { text: '还剩 ' + Math.max(0, Math.floor(diff / 3600000)) + ' 小时', cls: 'tag-warn' }
  return { text: '截止 ' + fmt(a.dueAt), cls: 'tag-plain' }
}

async function load() {
  loading.value = true
  try {
    const [c, list] = await Promise.all([
      courseApi.detail(courseId),
      assignmentApi.listByCourse(courseId),
    ])
    course.value = c
    assignments.value = list
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="wrap">
    <div class="back">
      <a @click="router.push('/student')">← 我的课程</a>
    </div>

    <div v-if="course" class="page-head">
      <h1>{{ course.name }}</h1>
      <div class="row text-sm text-dim mt-8 wrap-flex">
        <span class="tag tag-primary">{{ course.term }}</span>
        <span>课程码 <b class="mono">{{ course.code }}</b></span>
        <span>· {{ course.assignmentCount }} 个作业</span>
      </div>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="loading" class="empty">加载中…</div>

    <div v-else-if="assignments.length === 0" class="panel empty">这门课还没有作业</div>

    <div v-else class="col" style="gap: 12px">
      <div
        v-for="a in assignments"
        :key="a.id"
        class="panel assignment-row"
        @click="router.push(`/student/assignment/${a.id}`)"
      >
        <div class="grow">
          <div class="row wrap-flex" style="gap: 8px; margin-bottom: 4px">
            <span class="a-title">{{ a.title }}</span>
            <span :class="['tag', dueState(a).cls]">{{ dueState(a).text }}</span>
            <span v-if="a.currentSpecVersion == null" class="tag tag-warn">未发布清单</span>
          </div>
          <div class="text-xs text-dim">
            <span v-if="a.currentSpecVersion != null">清单 v{{ a.currentSpecVersion }}</span>
            <span v-if="a.maxSizeMb"> · 包大小上限 {{ a.maxSizeMb }}MB</span>
            <span v-if="a.mySubmitCount"> · 已提交 {{ a.mySubmitCount }} 次</span>
          </div>
        </div>
        <div class="score-cell">
          <template v-if="a.myScore != null">
            <div class="score" :class="a.myScore >= 80 ? 'ok' : a.myScore >= 60 ? 'mid' : 'bad'">
              {{ a.myScore }}
            </div>
            <div class="text-xs text-dim">我的得分</div>
          </template>
          <template v-else>
            <div class="text-sm text-dim">未提交</div>
          </template>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.back { margin-bottom: 14px; font-size: 13.5px; }
.back a { cursor: pointer; color: var(--text-2); }
.back a:hover { color: var(--primary); text-decoration: none; }
.page-head h1 { font-size: 20px; margin: 0; font-weight: 650; }

.assignment-row {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 16px 20px;
  cursor: pointer;
  transition: border-color 0.15s, box-shadow 0.15s;
}
.assignment-row:hover {
  border-color: #cdd7f5;
  box-shadow: 0 4px 14px rgba(43, 92, 255, 0.07);
}
.a-title { font-size: 15px; font-weight: 600; }
.score-cell { text-align: center; min-width: 64px; }
.score { font-size: 22px; font-weight: 700; line-height: 1.2; font-family: var(--mono); }
.score.ok { color: var(--pass); }
.score.mid { color: var(--warn); }
.score.bad { color: var(--fail); }
</style>
