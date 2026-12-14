<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { courseApi } from '../../api'

const router = useRouter()
const loading = ref(true)
const courses = ref([])
const error = ref('')
const showCreate = ref(false)
const creating = ref(false)
const form = ref({ name: '', term: '2026-2027-1', description: '' })
const created = ref(null)

async function load() {
  loading.value = true
  try {
    courses.value = await courseApi.list()
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function create() {
  if (!form.value.name.trim()) return
  creating.value = true
  error.value = ''
  try {
    const r = await courseApi.create({
      name: form.value.name.trim(),
      term: form.value.term.trim(),
      description: form.value.description.trim(),
    })
    created.value = r
    form.value = { name: '', term: '2026-2027-1', description: '' }
    await load()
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
    <div class="row row-between mb-16 wrap-flex">
      <div>
        <h1 class="page-title">我的课程</h1>
        <p class="text-dim text-sm" style="margin: 4px 0 0">建课程 → 建作业 → 写验收清单 → 看全班分布</p>
      </div>
      <button class="btn btn-primary" @click="showCreate = !showCreate">
        {{ showCreate ? '收起' : '+ 新建课程' }}
      </button>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>

    <div v-if="created" class="alert alert-success">
      课程已创建，课程码
      <b class="mono" style="font-size: 15px; letter-spacing: 2px">{{ created.code }}</b>
      —— 把这个码发给学生，他们就能加入。
    </div>

    <div v-if="showCreate" class="panel panel-pad mb-16">
      <div class="field">
        <label>课程名称</label>
        <input v-model="form.name" class="input" placeholder="如：2026-2027-1 Java Web 实训" />
      </div>
      <div class="row" style="gap: 12px">
        <div class="field grow">
          <label>学期</label>
          <input v-model="form.term" class="input" placeholder="2026-2027-1" />
        </div>
        <div class="field grow">
          <label>描述（可选）</label>
          <input v-model="form.description" class="input" placeholder="一句话说明" />
        </div>
      </div>
      <button class="btn btn-primary" :disabled="creating" @click="create">
        <span v-if="creating" class="spinner"></span>
        <span v-else>创建</span>
      </button>
    </div>

    <div v-if="loading" class="empty">加载中…</div>
    <div v-else-if="courses.length === 0" class="panel empty">
      还没有课程<br />
      <span class="text-xs">点右上角「新建课程」开始</span>
    </div>

    <div v-else class="course-grid">
      <div v-for="c in courses" :key="c.id" class="panel course-card" @click="router.push(`/teacher/course/${c.id}`)">
        <div class="row row-between mb-8">
          <span class="tag tag-primary">{{ c.term }}</span>
          <span class="code-chip mono">{{ c.code }}</span>
        </div>
        <div class="course-name">{{ c.name }}</div>
        <div class="course-meta">
          <span>{{ c.assignmentCount }} 个作业</span>
          <span>· {{ c.memberCount }} 名学生</span>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.page-title { font-size: 20px; margin: 0; font-weight: 650; }
.course-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(280px, 1fr)); gap: 14px; }
.course-card {
  padding: 18px;
  cursor: pointer;
  transition: transform 0.15s, box-shadow 0.15s, border-color 0.15s;
}
.course-card:hover {
  transform: translateY(-2px);
  border-color: #cdd7f5;
  box-shadow: 0 6px 20px rgba(43, 92, 255, 0.09);
}
.course-name { font-size: 15.5px; font-weight: 600; margin-bottom: 6px; }
.course-meta { font-size: 12.5px; color: var(--text-3); }
.code-chip {
  font-family: var(--mono);
  font-size: 12px;
  letter-spacing: 1.5px;
  color: var(--text-2);
  background: var(--border-2);
  padding: 2px 8px;
  border-radius: 5px;
}
</style>
