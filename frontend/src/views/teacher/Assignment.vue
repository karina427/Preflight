<script setup>
import { ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { assignmentApi } from '../../api'

const route = useRoute()
const router = useRouter()
const assignmentId = route.params.id

const assignment = ref(null)
const loading = ref(true)
const error = ref('')

function fmt(dt) {
  if (!dt) return '无'
  return String(dt).replace('T', ' ').slice(0, 16)
}

async function load() {
  loading.value = true
  try {
    assignment.value = await assignmentApi.detail(assignmentId)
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
    <div class="back"><a @click="router.back()">← 返回</a></div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="loading" class="empty">加载中…</div>

    <template v-else-if="assignment">
      <div class="panel panel-pad">
        <h1 class="page-title">{{ assignment.title }}</h1>
        <div class="meta">
          <span>截止：{{ fmt(assignment.dueAt) }}</span>
          <span>{{ assignment.allowLate ? '允许迟交' : '不允许迟交' }}</span>
          <span>包大小上限 {{ assignment.maxSizeMb }}MB</span>
        </div>
        <p v-if="assignment.description" class="desc">{{ assignment.description }}</p>
      </div>

      <div class="action-grid">
        <div class="panel action-card" @click="router.push(`/teacher/assignment/${assignmentId}/spec`)">
          <div class="ac-icon">📋</div>
          <div class="ac-title">验收清单</div>
          <div class="ac-desc">
            <template v-if="assignment.currentSpec">
              当前 v{{ assignment.currentSpec.version }}，{{ assignment.currentSpec.checkCount }} 条检查
            </template>
            <template v-else>
              <span class="c-warn">还没发布</span>——学生无法提交
            </template>
          </div>
        </div>

        <div class="panel action-card" @click="router.push(`/teacher/assignment/${assignmentId}/stats`)">
          <div class="ac-icon">📊</div>
          <div class="ac-title">全班分布</div>
          <div class="ac-desc">谁卡在哪一项、下节课该讲什么</div>
        </div>
      </div>
    </template>
  </div>
</template>

<style scoped>
.back { margin-bottom: 14px; font-size: 13.5px; }
.back a { cursor: pointer; color: var(--text-2); }
.back a:hover { color: var(--primary); text-decoration: none; }
.page-title { font-size: 19px; margin: 0 0 8px; font-weight: 650; }
.meta { display: flex; gap: 14px; flex-wrap: wrap; font-size: 13px; color: var(--text-2); }
.desc { margin: 12px 0 0; font-size: 13.5px; color: var(--text-2); line-height: 1.7; white-space: pre-wrap; }
.c-warn { color: var(--warn); font-weight: 600; }

.action-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
  gap: 14px;
  margin-top: 16px;
}
.action-card {
  padding: 20px;
  cursor: pointer;
  transition: transform 0.15s, box-shadow 0.15s, border-color 0.15s;
}
.action-card:hover {
  transform: translateY(-2px);
  border-color: #cdd7f5;
  box-shadow: 0 6px 20px rgba(43, 92, 255, 0.09);
}
.ac-icon { font-size: 22px; margin-bottom: 10px; }
.ac-title { font-size: 15px; font-weight: 600; margin-bottom: 4px; }
.ac-desc { font-size: 13px; color: var(--text-2); line-height: 1.6; }
</style>
