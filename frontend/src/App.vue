<script setup>
import { RouterView, useRouter, useRoute } from 'vue-router'
import { computed } from 'vue'
import { useAuthStore } from './stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const showHeader = computed(() => route.name !== 'login')

function logout() {
  auth.logout()
  router.push('/login')
}

function goHome() {
  router.push(auth.isTeacher ? '/teacher' : '/student')
}
</script>

<template>
  <div class="app-shell">
    <header v-if="showHeader" class="topbar">
      <div class="topbar-inner">
        <div class="brand" @click="goHome">
          <span class="brand-mark">PF</span>
          <span class="brand-text">
            <b>过关 Preflight</b>
            <em>交作业前，先过一遍</em>
          </span>
        </div>
        <div class="row" v-if="auth.isLogin">
          <span class="who">
            <span class="tag tag-plain">{{ auth.isTeacher ? '教师' : '学生' }}</span>
            <span class="who-name">{{ auth.displayName }}</span>
          </span>
          <button class="btn btn-sm" @click="logout">退出</button>
        </div>
      </div>
    </header>

    <RouterView />
  </div>
</template>

<style scoped>
.topbar {
  position: sticky;
  top: 0;
  z-index: 50;
  background: rgba(255, 255, 255, 0.88);
  backdrop-filter: blur(12px);
  border-bottom: 1px solid var(--border);
}
.topbar-inner {
  max-width: 1080px;
  margin: 0 auto;
  padding: 11px 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
  user-select: none;
}
.brand-mark {
  width: 32px;
  height: 32px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #2b5cff, #5b8cff);
  color: #fff;
  font-weight: 700;
  font-size: 13px;
  border-radius: 8px;
  letter-spacing: -0.5px;
}
.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}
.brand-text b { font-size: 15px; font-weight: 650; }
.brand-text em {
  font-style: normal;
  font-size: 11.5px;
  color: var(--text-3);
}
.who { display: flex; align-items: center; gap: 8px; }
.who-name { font-size: 13.5px; color: var(--text-2); }

@media (max-width: 640px) {
  .topbar-inner { padding: 10px 14px; }
  .brand-text em { display: none; }
  .who-name { display: none; }
}
</style>
