<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { courseApi } from '../../api'

const router = useRouter()
const loading = ref(true)
const courses = ref([])
const error = ref('')
const joinCode = ref('')
const joining = ref(false)
const joinMsg = ref('')

async function load() {
  loading.value = true
  error.value = ''
  try {
    courses.value = await courseApi.list()
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function join() {
  const code = joinCode.value.trim().toUpperCase()
  if (code.length !== 6) {
    joinMsg.value = '课程码为 6 位'
    return
  }
  joining.value = true
  joinMsg.value = ''
  try {
    const r = await courseApi.join(code)
    joinMsg.value = r.alreadyJoined ? `你已在「${r.name}」中` : `已加入「${r.name}」`
    joinCode.value = ''
    await load()
  } catch (e) {
    joinMsg.value = e.message
  } finally {
    joining.value = false
  }
}

function openCourse(c) {
  router.push(`/student/course/${c.id}`)
}

onMounted(load)
</script>

<template>
  <div class="wrap">
    <div class="page-head">
      <h1>我的课程</h1>
      <p class="text-dim text-sm">选一门课，看本次作业该检查什么</p>
    </div>

    <div class="panel panel-pad join-box">
      <div class="row row-between wrap-flex">
        <div>
          <div style="font-weight: 600; margin-bottom: 2px">加入新课程</div>
          <div class="text-xs text-dim">输入老师给的 6 位课程码</div>
        </div>
        <div class="row">
          <input
            v-model="joinCode"
            class="input code-input"
            placeholder="ABC123"
            maxlength="6"
            @keyup.enter="join"
            style="text-transform: uppercase"
          />
          <button class="btn btn-primary" :disabled="joining" @click="join">
            <span v-if="joining" class="spinner"></span>
            <span v-else>加入</span>
          </button>
        </div>
      </div>
      <div v-if="joinMsg" class="text-sm mt-8" :class="joinMsg.includes('已') ? 'text-ok' : 'text-bad'">
        {{ joinMsg }}
      </div>
    </div>

    <div v-if="error" class="alert alert-error mt-16">{{ error }}</div>

    <div v-if="loading" class="empty">加载中…</div>

    <div v-else-if="courses.length === 0" class="panel empty">
      还没有加入任何课程<br />
      <span class="text-xs">向老师要一个 6 位课程码，在上方加入</span>
    </div>

    <div v-else class="course-grid">
      <div v-for="c in courses" :key="c.id" class="panel course-card" @click="openCourse(c)">
        <div class="row row-between mb-8">
          <span class="tag tag-primary">{{ c.term }}</span>
          <span class="text-xs text-dim mono">{{ c.code }}</span>
        </div>
        <div class="course-name">{{ c.name }}</div>
        <div v-if="c.description" class="text-sm text-dim course-desc">{{ c.description }}</div>
        <div class="course-meta">
          <span>{{ c.assignmentCount }} 个作业</span>
          <span v-if="c.memberCount != null">· {{ c.memberCount }} 人</span>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.page-head { margin-bottom: 18px; }
.page-head h1 { font-size: 20px; margin: 0 0 4px; font-weight: 650; }
.page-head p { margin: 0; }

.join-box { margin-bottom: 18px; }
.code-input {
  width: 130px;
  font-family: var(--mono);
  font-size: 15px;
  letter-spacing: 2px;
  text-align: center;
  font-weight: 600;
}
.text-ok { color: var(--pass); }
.text-bad { color: var(--fail); }

.course-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 14px;
}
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
.course-name { font-size: 15.5px; font-weight: 600; margin-bottom: 4px; }
.course-desc {
  overflow: hidden;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  line-height: 1.5;
}
.course-meta { margin-top: 12px; font-size: 12.5px; color: var(--text-3); }
</style>
