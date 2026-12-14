<script setup>
import { ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useAuthStore } from '../stores/auth'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const mode = ref('login')
const loading = ref(false)
const error = ref('')

const form = ref({
  email: '',
  password: '',
  name: '',
  role: 'STUDENT',
  studentNo: '',
})

async function submit() {
  error.value = ''
  loading.value = true
  try {
    if (mode.value === 'login') {
      await auth.login(form.value.email.trim(), form.value.password)
    } else {
      await auth.register({
        email: form.value.email.trim(),
        password: form.value.password,
        name: form.value.name.trim(),
        role: form.value.role,
        studentNo: form.value.role === 'STUDENT' ? form.value.studentNo.trim() : null,
      })
      await auth.login(form.value.email.trim(), form.value.password)
    }
    const redirect = route.query.redirect
    if (redirect) {
      router.push(redirect)
    } else {
      router.push(auth.isTeacher ? '/teacher' : '/student')
    }
  } catch (e) {
    error.value = e.message || '操作失败'
  } finally {
    loading.value = false
  }
}

function switchMode(m) {
  mode.value = m
  error.value = ''
}
</script>

<template>
  <div class="login-page">
    <div class="login-box">
      <div class="login-brand">
        <div class="brand-mark">PF</div>
        <h1>过关 Preflight</h1>
        <p>交作业前，先自己过一遍</p>
      </div>

      <div class="tabs">
        <button :class="['tab', { active: mode === 'login' }]" @click="switchMode('login')">登录</button>
        <button :class="['tab', { active: mode === 'register' }]" @click="switchMode('register')">注册</button>
      </div>

      <form @submit.prevent="submit">
        <div class="field">
          <label>邮箱</label>
          <input v-model="form.email" class="input" type="email" placeholder="you@example.com" required />
        </div>

        <div class="field">
          <label>密码</label>
          <input
            v-model="form.password"
            class="input"
            type="password"
            :placeholder="mode === 'register' ? '8~32 位，含字母和数字' : '请输入密码'"
            required
          />
        </div>

        <template v-if="mode === 'register'">
          <div class="field">
            <label>姓名</label>
            <input v-model="form.name" class="input" placeholder="真实姓名" required />
          </div>

          <div class="field">
            <label>身份</label>
            <div class="role-pick">
              <button
                type="button"
                :class="['role-btn', { active: form.role === 'STUDENT' }]"
                @click="form.role = 'STUDENT'"
              >
                <b>我是学生</b>
                <span>交作业、看检查报告</span>
              </button>
              <button
                type="button"
                :class="['role-btn', { active: form.role === 'TEACHER' }]"
                @click="form.role = 'TEACHER'"
              >
                <b>我是教师</b>
                <span>建课程、写验收清单</span>
              </button>
            </div>
          </div>

          <div v-if="form.role === 'STUDENT'" class="field">
            <label>学号</label>
            <input v-model="form.studentNo" class="input" placeholder="用于班级统计" required />
          </div>
        </template>

        <div v-if="error" class="alert alert-error">{{ error }}</div>

        <button class="btn btn-primary btn-block btn-lg" type="submit" :disabled="loading">
          <span v-if="loading" class="spinner"></span>
          <span v-else>{{ mode === 'login' ? '登录' : '注册并登录' }}</span>
        </button>
      </form>

      <p class="demo-tip">
        演示账号：教师 <code>teacher@demo.com</code> / <code>Teacher123</code>
      </p>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px 16px;
  background:
    radial-gradient(circle at 20% 10%, #e8eeff 0%, transparent 45%),
    radial-gradient(circle at 85% 80%, #eaf6ff 0%, transparent 45%),
    var(--bg);
}
.login-box {
  width: 100%;
  max-width: 420px;
  background: #fff;
  border: 1px solid var(--border);
  border-radius: 14px;
  padding: 32px 28px;
  box-shadow: 0 4px 24px rgba(31, 35, 41, 0.07);
}
.login-brand {
  text-align: center;
  margin-bottom: 24px;
}
.login-brand .brand-mark {
  width: 46px;
  height: 46px;
  margin: 0 auto 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #2b5cff, #5b8cff);
  color: #fff;
  font-weight: 700;
  font-size: 16px;
  border-radius: 12px;
}
.login-brand h1 {
  font-size: 20px;
  margin: 0 0 4px;
  font-weight: 650;
}
.login-brand p {
  margin: 0;
  font-size: 13px;
  color: var(--text-3);
}
.tabs {
  display: flex;
  gap: 6px;
  padding: 4px;
  background: var(--border-2);
  border-radius: 9px;
  margin-bottom: 20px;
}
.tab {
  flex: 1;
  padding: 8px;
  font-size: 13.5px;
  font-family: inherit;
  font-weight: 500;
  color: var(--text-2);
  background: transparent;
  border: none;
  border-radius: 7px;
  cursor: pointer;
  transition: all 0.15s;
}
.tab.active {
  background: #fff;
  color: var(--text);
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.08);
}
.role-pick { display: flex; gap: 8px; }
.role-btn {
  flex: 1;
  padding: 10px 12px;
  text-align: left;
  font-family: inherit;
  background: #fff;
  border: 1.5px solid var(--border);
  border-radius: 8px;
  cursor: pointer;
  transition: all 0.15s;
}
.role-btn b { display: block; font-size: 13.5px; color: var(--text); margin-bottom: 2px; }
.role-btn span { font-size: 11.5px; color: var(--text-3); }
.role-btn.active {
  border-color: var(--primary);
  background: var(--primary-light);
}
.demo-tip {
  margin: 18px 0 0;
  text-align: center;
  font-size: 12px;
  color: var(--text-3);
}
.demo-tip code {
  font-family: var(--mono);
  background: var(--border-2);
  padding: 1px 5px;
  border-radius: 4px;
  font-size: 11.5px;
}
</style>
