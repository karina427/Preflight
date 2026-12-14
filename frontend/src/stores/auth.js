import { defineStore } from 'pinia'
import { authApi } from '../api'

export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: localStorage.getItem('pf_token') || '',
    user: JSON.parse(localStorage.getItem('pf_user') || 'null'),
  }),

  getters: {
    isLogin: (s) => !!s.token,
    isTeacher: (s) => s.user && (s.user.role === 'TEACHER' || s.user.role === 'ADMIN'),
    isStudent: (s) => s.user && s.user.role === 'STUDENT',
    displayName: (s) => (s.user ? s.user.name : ''),
  },

  actions: {
    async login(email, password) {
      const data = await authApi.login({ email, password })
      this.token = data.token
      this.user = data.user
      localStorage.setItem('pf_token', data.token)
      localStorage.setItem('pf_user', JSON.stringify(data.user))
      return data
    },

    async register(payload) {
      return authApi.register(payload)
    },

    async fetchMe() {
      if (!this.token) return null
      try {
        const me = await authApi.me()
        this.user = me
        localStorage.setItem('pf_user', JSON.stringify(me))
        return me
      } catch {
        this.logout()
        return null
      }
    },

    logout() {
      this.token = ''
      this.user = null
      localStorage.removeItem('pf_token')
      localStorage.removeItem('pf_user')
    },
  },
})
