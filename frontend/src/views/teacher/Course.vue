<script setup>
import { ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { courseApi, assignmentApi } from '../../api'

const route = useRoute()
const router = useRouter()
const courseId = route.params.id

const course = ref(null)
const assignments = ref([])
const members = ref([])
const loading = ref(true)
const error = ref('')
const tab = ref('assignments')

const showCreate = ref(false)
const creating = ref(false)
const form = ref({ title: '', description: '', dueAt: '', allowLate: true, maxSizeMb: 20 })

function fmt(dt) {
  if (!dt) return ''
  return String(dt).replace('T', ' ').slice(0, 16)
}

async function load() {
  loading.value = true
  try {
    const [c, list, m] = await Promise.all([
      courseApi.detail(courseId),
      assignmentApi.listByCourse(courseId),
      courseApi.members(courseId, 1, 100),
    ])
    course.value = c
    assignments.value = list
    members.value = m.list || []
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function create() {
  if (!form.value.title.trim()) {
    error.value = '作业标题不能为空'
    return
  }
  creating.value = true
  error.value = ''
  try {
    const payload = {
      title: form.value.title.trim(),
      description: form.value.description.trim() || null,
      dueAt: form.value.dueAt ? form.value.dueAt.replace('T', ' ') + ':00' : null,
      allowLate: form.value.allowLate,
      maxSizeMb: Number(form.value.maxSizeMb) || 20,
    }
    const r = await assignmentApi.create(courseId, payload)
    showCreate.value = false
    form.value = { title: '', description: '', dueAt: '', allowLate: true, maxSizeMb: 20 }
    router.push(`/teacher/assignment/${r.id}/spec`)
  } catch (e) {
    error.value = e.message
  } finally {
    creating.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="wrap">
    <div class="back"><a @click="router.push('/teacher')">← 我的课程</a></div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="loading" class="empty">加载中…</div>

    <template v-else-if="course">
      <div class="row row-between mb-16 wrap-flex">
        <div>
          <h1 class="page-title">{{ course.name }}</h1>
          <div class="row text-sm text-dim mt-8 wrap-flex" style="gap: 12px">
            <span class="tag tag-primary">{{ course.term }}</span>
            <span>课程码 <b class="mono code-inline">{{ course.code }}</b></span>
            <span>· {{ members.length }} 名学生</span>
          </div>
        </div>
        <button class="btn btn-primary" @click="showCreate = !showCreate">
          {{ showCreate ? '收起' : '+ 新建作业' }}
        </button>
      </div>

      <div v-if="showCreate" class="panel panel-pad mb-16">
        <div class="field">
          <label>作业标题</label>
          <input v-model="form.title" class="input" placeholder="如：实验9-1 后端骨架验收" />
        </div>
        <div class="field">
          <label>说明（可选）</label>
          <textarea v-model="form.description" class="textarea" rows="2" placeholder="这次作业的要求"></textarea>
        </div>
        <div class="row wrap-flex" style="gap: 12px">
          <div class="field grow">
            <label>截止时间（可选）</label>
            <input v-model="form.dueAt" class="input" type="datetime-local" />
          </div>
          <div class="field" style="width: 140px">
            <label>大小上限(MB)</label>
            <input v-model="form.maxSizeMb" class="input" type="number" min="1" />
          </div>
          <div class="field" style="width: 130px">
            <label>允许迟交</label>
            <select v-model="form.allowLate" class="select">
              <option :value="true">允许</option>
              <option :value="false">不允许</option>
            </select>
          </div>
        </div>
        <button class="btn btn-primary" :disabled="creating" @click="create">
          <span v-if="creating" class="spinner"></span>
          <span v-else>创建并去写清单</span>
        </button>
      </div>

      <div class="tabs-line">
        <button :class="['tl', { active: tab === 'assignments' }]" @click="tab = 'assignments'">
          作业（{{ assignments.length }}）
        </button>
        <button :class="['tl', { active: tab === 'members' }]" @click="tab = 'members'">
          学生（{{ members.length }}）
        </button>
      </div>

      <!-- 作业列表 -->
      <template v-if="tab === 'assignments'">
        <div v-if="assignments.length === 0" class="panel empty">
          还没有作业，点右上角新建
        </div>
        <div v-else class="col" style="gap: 12px">
          <div v-for="a in assignments" :key="a.id" class="panel a-row">
            <div class="grow">
              <div class="row wrap-flex" style="gap: 8px; margin-bottom: 4px">
                <span class="a-title">{{ a.title }}</span>
                <span v-if="a.currentSpecVersion == null" class="tag tag-warn">未发布清单</span>
                <span v-else class="tag tag-primary">清单 v{{ a.currentSpecVersion }}</span>
              </div>
              <div class="text-xs text-dim">
                <span v-if="a.dueAt">截止 {{ fmt(a.dueAt) }}</span>
                <span v-else>无截止时间</span>
                <span v-if="a.allowLate"> · 允许迟交</span>
                <span v-if="a.submitCount != null"> · {{ a.submitCount }} 人已提交</span>
              </div>
            </div>
            <div class="row" style="gap: 8px">
              <button class="btn btn-sm" @click="router.push(`/teacher/assignment/${a.id}/spec`)">
                编辑清单
              </button>
              <button
                class="btn btn-sm btn-primary"
                @click="router.push(`/teacher/assignment/${a.id}/stats`)"
              >
                看分布
              </button>
            </div>
          </div>
        </div>
      </template>

      <!-- 学生列表 -->
      <template v-else>
        <div class="panel">
          <table class="table">
            <thead>
              <tr>
                <th>学号</th>
                <th>姓名</th>
                <th>加入时间</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="m in members" :key="m.studentNo">
                <td class="mono">{{ m.studentNo }}</td>
                <td>{{ m.name }}</td>
                <td class="text-dim text-sm">{{ fmt(m.joinedAt) }}</td>
              </tr>
            </tbody>
          </table>
          <div v-if="members.length === 0" class="empty">还没有学生加入</div>
        </div>
      </template>
    </template>
  </div>
</template>

<style scoped>
.back { margin-bottom: 14px; font-size: 13.5px; }
.back a { cursor: pointer; color: var(--text-2); }
.back a:hover { color: var(--primary); text-decoration: none; }
.page-title { font-size: 20px; margin: 0; font-weight: 650; }
.code-inline {
  background: var(--primary-light);
  color: var(--primary);
  padding: 1px 7px;
  border-radius: 5px;
  letter-spacing: 1.5px;
}
.tabs-line {
  display: flex;
  gap: 4px;
  border-bottom: 1px solid var(--border);
  margin-bottom: 16px;
}
.tl {
  padding: 9px 16px;
  font-family: inherit;
  font-size: 14px;
  font-weight: 500;
  color: var(--text-2);
  background: none;
  border: none;
  border-bottom: 2px solid transparent;
  cursor: pointer;
  margin-bottom: -1px;
}
.tl.active { color: var(--primary); border-bottom-color: var(--primary); }
.a-row { display: flex; align-items: center; gap: 14px; padding: 15px 18px; }
.a-title { font-size: 14.5px; font-weight: 600; }
</style>
