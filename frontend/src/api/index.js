import axios from 'axios'

// 后端地址：本地开发走 /api（Vite 代理或 serve-dist 代理）；
// 部署到 GitHub Pages 时由构建变量 VITE_API_BASE 指向后端公网地址。
const API_BASE = import.meta.env.VITE_API_BASE || '/api'

const http = axios.create({
  baseURL: API_BASE,
  timeout: 60000,
})

// 请求拦截：带上 token
http.interceptors.request.use((config) => {
  const token = localStorage.getItem('pf_token')
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

// 响应拦截：统一解包 {code, message, data}
http.interceptors.response.use(
  (res) => {
    const body = res.data
    if (body && typeof body.code === 'number') {
      if (body.code === 200) {
        return body.data
      }
      const err = new Error(body.message || '请求失败')
      err.code = body.code
      if (body.code === 401) {
        localStorage.removeItem('pf_token')
        localStorage.removeItem('pf_user')
        if (!location.hash.includes('/login')) {
          location.hash = '#/login'
        }
      }
      throw err
    }
    return body
  },
  (error) => {
    // 网络层错误
    if (error.response) {
      const body = error.response.data
      const msg = body && body.message ? body.message : `请求失败（${error.response.status}）`
      const e = new Error(msg)
      e.code = body && body.code
      throw e
    }
    if (error.code === 'ECONNABORTED') {
      throw new Error('请求超时，检查任务可能仍在后台执行，请稍后刷新')
    }
    throw new Error('网络异常，请确认后端服务已启动')
  }
)

export default http

/* ===== 业务接口封装 ===== */

export const authApi = {
  register: (data) => http.post('/auth/register', data),
  login: (data) => http.post('/auth/login', data),
  me: () => http.get('/auth/me'),
  logout: () => http.post('/auth/logout'),
}

export const courseApi = {
  list: () => http.get('/courses'),
  create: (data) => http.post('/courses', data),
  detail: (id) => http.get(`/courses/${id}`),
  update: (id, data) => http.put(`/courses/${id}`, data),
  join: (code) => http.post('/courses/join', { code }),
  members: (id, page = 1, size = 20) =>
    http.get(`/courses/${id}/members`, { params: { page, size } }),
}

export const assignmentApi = {
  listByCourse: (courseId) => http.get(`/courses/${courseId}/assignments`),
  create: (courseId, data) => http.post(`/courses/${courseId}/assignments`, data),
  detail: (id) => http.get(`/assignments/${id}`),
  update: (id, data) => http.put(`/assignments/${id}`, data),
}

export const specApi = {
  publish: (assignmentId, yamlContent) =>
    http.post(`/assignments/${assignmentId}/specs`, { yamlContent }),
  list: (assignmentId) => http.get(`/assignments/${assignmentId}/specs`),
  detail: (id) => http.get(`/specs/${id}`),
  validate: (yamlContent) => http.post('/specs/validate', { yamlContent }),
}

export const submissionApi = {
  upload: (assignmentId, file, onProgress) => {
    const form = new FormData()
    form.append('file', file)
    return http.post(`/assignments/${assignmentId}/submissions`, form, {
      headers: { 'Content-Type': 'multipart/form-data' },
      timeout: 180000,
      onUploadProgress: onProgress,
    })
  },
  status: (id) => http.get(`/submissions/${id}`),
  results: (id) => http.get(`/submissions/${id}/results`),
  mySubmissions: (assignmentId) => http.get(`/assignments/${assignmentId}/my-submissions`),
  listLatest: (assignmentId, params) =>
    http.get(`/assignments/${assignmentId}/submissions`, { params }),
  regrade: (id) => http.post(`/submissions/${id}/regrade`),
}

export const statsApi = {
  assignmentStats: (id) => http.get(`/assignments/${id}/stats`),
  explain: (checkResultId) => http.post(`/check-results/${checkResultId}/explain`),
  report: (assignmentId) => http.post(`/assignments/${id}/report`),
  health: () => http.get('/health'),
}
