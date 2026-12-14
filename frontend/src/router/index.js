import { createRouter, createWebHashHistory } from 'vue-router'
import { useAuthStore } from '../stores/auth'

const routes = [
  { path: '/login', name: 'login', component: () => import('../views/Login.vue'), meta: { guest: true } },
  { path: '/', redirect: () => {
      const store = useAuthStore()
      if (!store.isLogin) return '/login'
      return store.isTeacher ? '/teacher' : '/student'
    } },

  // 学生端
  { path: '/student', name: 'student-home', component: () => import('../views/student/Home.vue') },
  { path: '/student/course/:id', name: 'student-course', component: () => import('../views/student/Course.vue') },
  { path: '/student/assignment/:id', name: 'student-assignment', component: () => import('../views/student/Assignment.vue') },
  { path: '/student/submission/:id', name: 'student-result', component: () => import('../views/student/Result.vue') },

  // 教师端
  { path: '/teacher', name: 'teacher-home', component: () => import('../views/teacher/Home.vue') },
  { path: '/teacher/course/:id', name: 'teacher-course', component: () => import('../views/teacher/Course.vue') },
  { path: '/teacher/assignment/:id', name: 'teacher-assignment', component: () => import('../views/teacher/Assignment.vue') },
  { path: '/teacher/assignment/:id/spec', name: 'teacher-spec', component: () => import('../views/teacher/SpecEditor.vue') },
  { path: '/teacher/assignment/:id/stats', name: 'teacher-stats', component: () => import('../views/teacher/Stats.vue') },

  { path: '/:pathMatch(.*)*', redirect: '/' },
]

const router = createRouter({
  history: createWebHashHistory(),
  routes,
})

router.beforeEach((to) => {
  const store = useAuthStore()
  if (to.meta.guest) {
    if (store.isLogin) {
      return store.isTeacher ? '/teacher' : '/student'
    }
    return true
  }
  if (!store.isLogin) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  // 角色隔离
  if (to.path.startsWith('/teacher') && !store.isTeacher) {
    return '/student'
  }
  if (to.path.startsWith('/student') && store.isTeacher) {
    return '/teacher'
  }
  return true
})

export default router
