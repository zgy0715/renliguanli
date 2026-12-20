<template>
  <div class="page-container">
    <div class="page-header">
      <div>
        <h2 class="page-title">系统管理</h2>
        <p class="page-subtitle">用户与角色 · 真实操作审计 · 数据字典</p>
      </div>
    </div>

    <el-tabs v-model="activeTab">
      <!-- 用户管理 -->
      <el-tab-pane label="用户与角色" name="users">
        <div class="hrms-card">
          <div class="tab-toolbar">
            <el-button type="primary" @click="openCreate">新增账号</el-button>
            <span class="toolbar-hint">停用、改角色或重置密码后，该账号已签发的登录会话立即失效</span>
          </div>
          <el-table :data="users" stripe v-loading="userLoading">
            <el-table-column prop="id" label="ID" width="70" />
            <el-table-column prop="username" label="用户名" min-width="130" />
            <el-table-column prop="displayName" label="显示名称" min-width="130" />
            <el-table-column label="角色" width="160">
              <template #default="{ row }">
                <el-select :model-value="row.role" size="small" style="width: 135px" @change="(val: string) => changeRole(row, val)">
                  <el-option v-for="r in roles" :key="r" :label="roleText(r)" :value="r" />
                </el-select>
              </template>
            </el-table-column>
            <el-table-column label="绑定员工" width="100" align="center">
              <template #default="{ row }">{{ row.employeeId ?? '-' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="90" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status === 1 ? 'success' : 'info'">{{ row.status === 1 ? '启用' : '禁用' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="lastLoginAt" label="最近登录" width="170">
              <template #default="{ row }">{{ fmtTime(row.lastLoginAt) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="170" fixed="right">
              <template #default="{ row }">
                <el-button link :type="row.status === 1 ? 'danger' : 'success'" size="small" @click="toggleStatus(row)">
                  {{ row.status === 1 ? '停用' : '启用' }}
                </el-button>
                <el-button link type="primary" size="small" @click="resetPassword(row)">重置密码</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <!-- 数据字典 -->
      <el-tab-pane label="数据字典" name="dicts">
        <div class="hrms-card">
          <div class="tab-toolbar">
            <el-select v-model="dictType" size="default" clearable placeholder="全部字典类型" style="width: 200px" @change="loadDicts">
              <el-option v-for="t in dictTypes" :key="t.value" :label="t.label" :value="t.value" />
            </el-select>
          </div>
          <el-table :data="dicts" stripe>
            <el-table-column prop="id" label="ID" width="70" />
            <el-table-column prop="type" label="字典类型" min-width="160">
              <template #default="{ row }"><el-tag size="small" effect="plain">{{ row.type }}</el-tag></template>
            </el-table-column>
            <el-table-column prop="label" label="显示名" min-width="120" />
            <el-table-column prop="value" label="值" min-width="120" />
            <el-table-column prop="sort" label="排序" width="80" align="center" />
            <el-table-column label="状态" width="90" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status === 1 ? 'success' : 'info'">{{ row.status === 1 ? '启用' : '停用' }}</el-tag>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <!-- 操作日志 -->
      <el-tab-pane label="操作日志" name="logs">
        <div class="hrms-card">
          <div class="tab-toolbar log-filters">
            <el-select v-model="logFilters.module" clearable placeholder="模块" style="width: 130px" @change="searchLogs">
              <el-option v-for="m in logModules" :key="m" :label="m" :value="m" />
            </el-select>
            <el-select v-model="logFilters.action" clearable placeholder="操作类型" style="width: 130px" @change="searchLogs">
              <el-option v-for="a in logActions" :key="a" :label="actionText(a)" :value="a" />
            </el-select>
            <el-select v-model="logFilters.result" clearable placeholder="结果" style="width: 110px" @change="searchLogs">
              <el-option label="成功" value="SUCCESS" />
              <el-option label="失败" value="FAILURE" />
            </el-select>
            <el-input v-model="logFilters.keyword" clearable placeholder="搜索描述 / 操作人" style="width: 210px" @keyup.enter="searchLogs" @clear="searchLogs" />
            <el-button type="primary" @click="searchLogs">查询</el-button>
            <el-button @click="resetLogFilters">重置</el-button>
          </div>
          <el-table :data="logs" stripe v-loading="logLoading" empty-text="暂无符合条件的审计日志">
            <el-table-column prop="id" label="ID" width="70" />
            <el-table-column prop="operatorName" label="操作人" width="120" show-overflow-tooltip />
            <el-table-column prop="module" label="模块" width="110">
              <template #default="{ row }"><el-tag size="small" effect="plain">{{ row.module }}</el-tag></template>
            </el-table-column>
            <el-table-column label="操作" width="100">
              <template #default="{ row }">
                <el-tag size="small" :type="actionType(row.action)">{{ actionText(row.action) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="结果" width="85" align="center">
              <template #default="{ row }">
                <el-tag v-if="row.result" size="small" :type="row.result === 'SUCCESS' ? 'success' : 'danger'">
                  {{ row.result === 'SUCCESS' ? '成功' : '失败' }}
                </el-tag>
                <span v-else>-</span>
              </template>
            </el-table-column>
            <el-table-column prop="description" label="描述" min-width="260" show-overflow-tooltip />
            <el-table-column prop="ip" label="IP" width="130" />
            <el-table-column prop="createdAt" label="时间" width="170">
              <template #default="{ row }">{{ fmtTime(row.createdAt) }}</template>
            </el-table-column>
          </el-table>
          <div class="log-pager">
            <span class="pager-total">共 {{ logTotal }} 条</span>
            <el-pagination
              v-model:current-page="logPage"
              :page-size="logSize"
              :total="logTotal"
              layout="prev, pager, next"
              background
              @current-change="loadLogs"
            />
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>

    <!-- 新增账号 -->
    <el-dialog v-model="createVisible" title="新增账号" width="500px">
      <el-form label-width="88px">
        <el-form-item label="用户名" required>
          <el-input v-model="createForm.username" maxlength="32" placeholder="3-32 位字母、数字、下划线、点或短横线" />
        </el-form-item>
        <el-form-item label="显示名称" required>
          <el-input v-model="createForm.displayName" maxlength="64" placeholder="如：HR专员-小李" />
        </el-form-item>
        <el-form-item label="初始密码" required>
          <el-input v-model="createForm.password" type="password" show-password maxlength="64" placeholder="至少 6 位" />
        </el-form-item>
        <el-form-item label="角色" required>
          <el-select v-model="createForm.role" style="width: 100%">
            <el-option v-for="r in roles" :key="r" :label="roleText(r)" :value="r" />
          </el-select>
        </el-form-item>
        <el-form-item label="绑定员工ID">
          <el-input-number v-model="createForm.employeeId" :min="1" :controls="false" placeholder="员工/主管账号必填" style="width: 100%" />
        </el-form-item>
      </el-form>
      <div class="dialog-tip">员工与主管账号必须绑定员工档案，且一个员工档案仅能绑定一个账号。</div>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="createSubmitting" @click="submitCreate">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { systemApi } from '@/api'
import type { OperationLogItem, UserAccount } from '@/types'

const activeTab = ref('users')
const users = ref<UserAccount[]>([])
const userLoading = ref(false)
const dicts = ref<any[]>([])
const dictType = ref('')
// 与后端 DataSeeder.seedDict() 中的实际字典类型保持一致，避免筛选项无效
const dictTypes = [
  { value: 'gender', label: '性别' },
  { value: 'education', label: '学历' },
  { value: 'emp_status', label: '员工状态' },
  { value: 'att_status', label: '考勤状态' },
  { value: 'leave_type', label: '请假类型' },
  { value: 'pay_status', label: '薪酬状态' },
  { value: 'contract_type', label: '合同类型' },
  { value: 'contract_status', label: '合同状态' },
  { value: 'perf_rating', label: '绩效评级' },
  { value: 'recruit_status', label: '招聘阶段' },
  { value: 'todo_type', label: '待办类型' },
  { value: 'transfer_type', label: '异动类型' },
]
const roles = ['ADMIN', 'HR', 'MANAGER', 'EMPLOYEE']

const logs = ref<OperationLogItem[]>([])
const logLoading = ref(false)
const logPage = ref(1)
const logSize = 15
const logTotal = ref(0)
const logFilters = reactive({ module: '', action: '', result: '', keyword: '' })
const logModules = ['认证', '员工档案', '薪酬', '请假管理', '证明管理', '招聘', '考勤', '系统管理']

const logActions = ['CREATE', 'UPDATE', 'DELETE', 'LOGIN', 'EXPORT', 'APPROVE', 'REJECT', 'CANCEL']

const createVisible = ref(false)
const createSubmitting = ref(false)
const createForm = reactive({
  username: '',
  displayName: '',
  password: '',
  role: 'HR',
  employeeId: undefined as number | undefined,
})

function roleText(r: string) {
  return { ADMIN: '系统管理员', HR: 'HR专员', MANAGER: '部门主管', EMPLOYEE: '普通员工' }[r] || r
}
function actionText(a: string) {
  return ({ CREATE: '新增', UPDATE: '修改', DELETE: '删除', LOGIN: '登录', EXPORT: '导出', APPROVE: '通过', REJECT: '驳回', CANCEL: '撤回' } as Record<string, string>)[a] || a
}
function actionType(a: string) {
  return ({ CREATE: 'success', UPDATE: 'primary', DELETE: 'danger', LOGIN: 'info', EXPORT: 'warning', APPROVE: 'success', REJECT: 'danger', CANCEL: 'info' } as Record<string, any>)[a] || 'info'
}
function fmtTime(t: string | null) {
  return t ? t.replace('T', ' ').slice(0, 19) : '-'
}

async function loadDicts() {
  dicts.value = await systemApi.dicts(dictType.value || undefined)
}

async function loadUsers() {
  userLoading.value = true
  try {
    users.value = await systemApi.users()
  } finally {
    userLoading.value = false
  }
}

function openCreate() {
  createForm.username = ''
  createForm.displayName = ''
  createForm.password = ''
  createForm.role = 'HR'
  createForm.employeeId = undefined
  createVisible.value = true
}

async function submitCreate() {
  if (createSubmitting.value) return
  const username = createForm.username.trim()
  if (!/^[a-zA-Z0-9_.-]{3,32}$/.test(username)) {
    ElMessage.warning('用户名需为 3-32 位字母、数字、下划线、点或短横线')
    return
  }
  if (!createForm.displayName.trim()) {
    ElMessage.warning('请填写显示名称')
    return
  }
  if (createForm.password.length < 6 || createForm.password.length > 64) {
    ElMessage.warning('密码长度需为 6-64 位')
    return
  }
  if ((createForm.role === 'EMPLOYEE' || createForm.role === 'MANAGER') && !createForm.employeeId) {
    ElMessage.warning('员工/主管账号必须绑定员工档案')
    return
  }
  createSubmitting.value = true
  try {
    await systemApi.createUser({
      username,
      displayName: createForm.displayName.trim(),
      password: createForm.password,
      role: createForm.role,
      employeeId: createForm.employeeId || null,
    })
    ElMessage.success('账号已创建')
    createVisible.value = false
    await loadUsers()
  } finally {
    createSubmitting.value = false
  }
}

async function toggleStatus(row: UserAccount) {
  const disabling = row.status === 1
  if (disabling) {
    try {
      await ElMessageBox.confirm(
        `停用后账号「${row.username}」现有登录会话立即失效，且无法再次登录。确认停用？`,
        '停用账号',
        { type: 'warning', confirmButtonText: '确认停用', cancelButtonText: '取消' },
      )
    } catch {
      return
    }
  }
  await systemApi.updateUserStatus(row.id, disabling ? 0 : 1)
  ElMessage.success(disabling ? '账号已停用' : '账号已启用，请重新登录')
  await loadUsers()
}

async function changeRole(row: UserAccount, role: string) {
  if (role === row.role) return
  if ((role === 'EMPLOYEE' || role === 'MANAGER') && row.employeeId == null) {
    ElMessage.warning('员工/主管账号必须绑定员工档案，无法直接调整为该角色')
    await loadUsers()
    return
  }
  try {
    await ElMessageBox.confirm(
      `确认将账号「${row.username}」角色调整为「${roleText(role)}」？调整后该账号现有会话将立即失效。`,
      '调整角色',
      { type: 'warning' },
    )
  } catch {
    await loadUsers()
    return
  }
  await systemApi.updateUserRole(row.id, role)
  ElMessage.success('角色已调整')
  await loadUsers()
}

async function resetPassword(row: UserAccount) {
  let value = ''
  try {
    const res = await ElMessageBox.prompt(
      `为账号「${row.username}」设置新密码（6-64 位）。重置后该账号现有会话将立即失效。`,
      '重置密码',
      {
        inputType: 'password',
        inputPattern: /^.{6,64}$/,
        inputErrorMessage: '密码长度需为 6-64 位',
        confirmButtonText: '确认重置',
        cancelButtonText: '取消',
      },
    )
    value = res.value
  } catch {
    return
  }
  await systemApi.resetPassword(row.id, value)
  ElMessage.success('密码已重置')
}

async function loadLogs() {
  logLoading.value = true
  try {
    const res = await systemApi.logs({
      page: logPage.value,
      size: logSize,
      module: logFilters.module || undefined,
      action: logFilters.action || undefined,
      result: logFilters.result || undefined,
      keyword: logFilters.keyword.trim() || undefined,
    })
    logs.value = res.list
    logTotal.value = res.total
  } finally {
    logLoading.value = false
  }
}

function searchLogs() {
  logPage.value = 1
  loadLogs()
}

function resetLogFilters() {
  logFilters.module = ''
  logFilters.action = ''
  logFilters.result = ''
  logFilters.keyword = ''
  searchLogs()
}

onMounted(async () => {
  await Promise.all([loadUsers(), systemApi.dicts().then((d) => (dicts.value = d)), loadLogs()])
})
</script>

<style scoped>
.tab-toolbar {
  margin-bottom: 12px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.toolbar-hint {
  font-size: 12px;
  color: var(--hrms-text-3);
  margin-left: 4px;
}

.log-filters :deep(.el-input__wrapper),
.log-filters :deep(.el-select__wrapper) {
  margin-right: 0;
}

.log-pager {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 14px;
}

.pager-total {
  font-size: 12px;
  color: var(--hrms-text-3);
}

.dialog-tip {
  font-size: 12px;
  color: var(--hrms-text-3);
  line-height: 1.6;
  padding-left: 88px;
}
</style>
