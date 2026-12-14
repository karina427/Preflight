<script setup>
import { ref, onMounted, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { assignmentApi, specApi } from '../../api'

const route = useRoute()
const router = useRouter()
const assignmentId = route.params.id

const assignment = ref(null)
const specs = ref([])
const loading = ref(true)
const error = ref('')

const yaml = ref('')
const validating = ref(false)
const validation = ref(null)
const publishing = ref(false)
const publishMsg = ref('')

const TEMPLATE = `spec: preflight
version: 1
name: 作业X 验收清单
pass_score: 80

checks:
  - key: backend_compile
    name: 后端能编译
    type: command
    severity: error
    run: mvn -q -DskipTests compile
    cwd: backend
    timeout: 300
    hint: 先看第一条 ERROR，通常是版本或依赖问题。

  - key: mysql_config
    name: 配置了 MySQL 数据源
    type: file_contains
    severity: error
    path: backend/src/main/resources/application.yml
    patterns:
      - "jdbc:mysql://"

  - key: readme_steps
    name: README 写了启动步骤
    type: file_regex
    severity: warn
    path: README.md
    pattern: "(mvn|npm run|启动)"
    min_matches: 1

  - key: no_node_modules
    name: 未提交 node_modules
    type: dir_absent
    severity: error
    path: backend/node_modules

  - key: sql_script
    name: 提交了建表脚本
    type: file_exists
    severity: error
    path: sql/schema.sql
`

const lineCount = computed(() => yaml.value.split('\n').length)

async function load() {
  loading.value = true
  try {
    assignment.value = await assignmentApi.detail(assignmentId)
    specs.value = await specApi.list(assignmentId)
    if (assignment.value.currentSpec) {
      const cur = await specApi.detail(assignment.value.currentSpec.id)
      yaml.value = cur.yamlContent
    } else {
      yaml.value = TEMPLATE
    }
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function validate() {
  validating.value = true
  validation.value = null
  try {
    validation.value = await specApi.validate(yaml.value)
  } catch (e) {
    validation.value = { valid: false, errors: [{ field: '', message: e.message }] }
  } finally {
    validating.value = false
  }
}

async function publish() {
  publishing.value = true
  publishMsg.value = ''
  error.value = ''
  try {
    const v = await specApi.validate(yaml.value)
    validation.value = v
    if (!v.valid) {
      publishMsg.value = ''
      return
    }
    const r = await specApi.publish(assignmentId, yaml.value)
    publishMsg.value = `已发布 v${r.version}（${r.checkCount} 条检查），学生现在能看到新清单`
    specs.value = await specApi.list(assignmentId)
    assignment.value = await assignmentApi.detail(assignmentId)
  } catch (e) {
    error.value = e.message
  } finally {
    publishing.value = false
  }
}

function loadVersion(s) {
  specApi.detail(s.id).then((d) => {
    yaml.value = d.yamlContent
    publishMsg.value = `已载入 v${s.version} 的内容（保存后会成为新版本）`
  })
}

function resetTemplate() {
  yaml.value = TEMPLATE
  validation.value = null
  publishMsg.value = ''
}

function fmt(dt) {
  if (!dt) return ''
  return String(dt).replace('T', ' ').slice(0, 16)
}

onMounted(load)
</script>

<template>
  <div class="wrap">
    <div class="back"><a @click="router.back()">← 返回</a></div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="loading" class="empty">加载中…</div>

    <template v-else-if="assignment">
      <div class="row row-between mb-16 wrap-flex">
        <div>
          <h1 class="page-title">{{ assignment.title }}</h1>
          <p class="text-dim text-sm" style="margin: 4px 0 0">
            编写验收清单 · 学生提交后按此逐条检查
          </p>
        </div>
        <button class="btn" @click="router.push(`/teacher/assignment/${assignmentId}/stats`)">
          查看全班分布 →
        </button>
      </div>

      <div v-if="publishMsg" class="alert alert-success">{{ publishMsg }}</div>
      <div v-if="validation && !validation.valid" class="alert alert-error">
        清单有 {{ validation.errors.length }} 处问题，先修好才能发布：
        <ul style="margin: 8px 0 0; padding-left: 18px">
          <li v-for="(e, i) in validation.errors" :key="i">
            <code v-if="e.field" class="err-field">{{ e.field }}</code>
            {{ e.message }}
          </li>
        </ul>
      </div>
      <div v-else-if="validation && validation.valid" class="alert alert-success">
        校验通过：{{ validation.checkCount }} 条检查项，可以发布
      </div>

      <div class="editor-layout">
        <div class="panel editor-panel">
          <div class="panel-head">
            <h2 class="panel-title">清单 YAML</h2>
            <span class="text-xs text-dim mono">{{ lineCount }} 行</span>
          </div>
          <textarea v-model="yaml" class="yaml-editor" spellcheck="false"></textarea>
          <div class="editor-bar">
            <div class="row" style="gap: 8px">
              <button class="btn btn-sm" :disabled="validating" @click="validate">
                <span v-if="validating" class="spinner spinner-dark"></span>
                <span v-else>校验</span>
              </button>
              <button class="btn btn-sm" @click="resetTemplate">载入模板</button>
            </div>
            <button class="btn btn-primary btn-sm" :disabled="publishing" @click="publish">
              <span v-if="publishing" class="spinner"></span>
              <span v-else>发布新版本</span>
            </button>
          </div>
        </div>

        <div class="side">
          <div class="panel">
            <div class="panel-head">
              <h2 class="panel-title">版本历史</h2>
            </div>
            <div v-if="specs.length === 0" class="empty" style="padding: 24px">
              还没有发布过
            </div>
            <div v-for="s in specs" :key="s.id" class="ver-row">
              <div class="grow">
                <div class="row" style="gap: 6px">
                  <b>v{{ s.version }}</b>
                  <span
                    v-if="assignment.currentSpec && s.id === assignment.currentSpec.id"
                    class="tag tag-pass"
                    >当前生效</span
                  >
                </div>
                <div class="text-xs text-dim">{{ fmt(s.publishedAt) }} · {{ s.checkCount }} 条</div>
              </div>
              <button class="btn btn-sm" @click="loadVersion(s)">载入</button>
            </div>
          </div>

          <div class="panel panel-pad tips">
            <div class="tips-title">清单怎么写</div>
            <ul>
              <li><code>severity: error</code> 计入通过率，<code>warn</code> 不计入</li>
              <li><code>command</code> 类命令有黑名单，<code>curl</code> / <code>rm</code> 等会被拒绝</li>
              <li>路径一律相对工程根目录，禁止 <code>..</code> 越界</li>
              <li>发布即生成新版本，历史版本不会被覆盖</li>
              <li>完整规范见 <code>docs/03-清单规范.md</code></li>
            </ul>
          </div>
        </div>
      </div>
    </template>
  </div>
</template>

<style scoped>
.back { margin-bottom: 14px; font-size: 13.5px; }
.back a { cursor: pointer; color: var(--text-2); }
.back a:hover { color: var(--primary); text-decoration: none; }
.page-title { font-size: 20px; margin: 0; font-weight: 650; }

.editor-layout {
  display: grid;
  grid-template-columns: 1fr 300px;
  gap: 16px;
  align-items: start;
}
.editor-panel { display: flex; flex-direction: column; overflow: hidden; }
.yaml-editor {
  width: 100%;
  min-height: 460px;
  padding: 14px 16px;
  font-family: var(--mono);
  font-size: 12.5px;
  line-height: 1.65;
  color: #24292f;
  background: #fafbfc;
  border: none;
  border-top: 1px solid var(--border-2);
  outline: none;
  resize: vertical;
  tab-size: 2;
}
.editor-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 10px 16px;
  border-top: 1px solid var(--border-2);
  background: #fff;
}

.ver-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 11px 18px;
  border-bottom: 1px solid var(--border-2);
}
.ver-row:last-child { border-bottom: none; }

.err-field {
  font-family: var(--mono);
  font-size: 12px;
  background: rgba(217, 48, 37, 0.1);
  padding: 1px 5px;
  border-radius: 4px;
  margin-right: 4px;
}

.tips { background: #fafbfc; }
.tips-title { font-size: 13px; font-weight: 600; margin-bottom: 8px; color: var(--text-2); }
.tips ul { margin: 0; padding-left: 16px; }
.tips li { font-size: 12.5px; color: var(--text-2); line-height: 1.75; }
.tips code {
  font-family: var(--mono);
  font-size: 11.5px;
  background: #eef0f3;
  padding: 1px 4px;
  border-radius: 3px;
}

@media (max-width: 860px) {
  .editor-layout { grid-template-columns: 1fr; }
}
</style>
