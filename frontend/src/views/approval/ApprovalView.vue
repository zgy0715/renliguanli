<template>
  <div class="page-container">
    <div class="page-header">
      <div>
        <h2 class="page-title">审批中心</h2>
        <p class="page-subtitle">请假与证明审批 · 主管仅处理本人审批链上的申请，HR / 管理员可查看全部并审批</p>
      </div>
    </div>

    <div class="hrms-card">
      <el-tabs v-model="activeTab" @tab-change="onTabChange">
        <!-- 请假审批 -->
        <el-tab-pane label="请假审批" name="leave">
          <div class="tab-toolbar">
            <el-select v-model="leaveStatus" clearable placeholder="全部状态" style="width: 140px" @change="loadLeaves">
              <el-option label="待审批" value="PENDING" />
              <el-option label="已通过" value="APPROVED" />
              <el-option label="已驳回" value="REJECTED" />
              <el-option label="已撤回" value="CANCELLED" />
            </el-select>
            <el-button @click="loadLeaves">刷新</el-button>
            <span class="toolbar-hint">共 {{ leaveRows.length }} 条</span>
          </div>
          <el-table :data="leaveRows" stripe v-loading="leaveLoading" empty-text="暂无请假审批记录">
            <el-table-column label="申请人" min-width="150">
              <template #default="{ row }">
                <div class="emp-cell">
                  <span class="emp-name">{{ row.employeeName }}</span>
                  <span class="emp-meta">{{ row.employeeNo }} · {{ row.department }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="type" label="类型" width="80" />
            <el-table-column label="请假时间" min-width="215">
              <template #default="{ row }">{{ fmtDateTime(row.startTime) }} ~ {{ fmtDateTime(row.endTime) }}</template>
            </el-table-column>
            <el-table-column prop="days" label="天数" width="70" align="center" />
            <el-table-column prop="reason" label="原因" min-width="150" show-overflow-tooltip />
            <el-table-column label="状态" width="95" align="center">
              <template #default="{ row }"><StatusTag :status="row.status" /></template>
            </el-table-column>
            <el-table-column label="审批意见" min-width="130" show-overflow-tooltip>
              <template #default="{ row }">{{ row.approverComment || '-' }}</template>
            </el-table-column>
            <el-table-column label="提交时间" width="145">
              <template #default="{ row }">{{ fmtDateTime(row.createdAt) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="130" fixed="right">
              <template #default="{ row }">
                <template v-if="row.canDecide">
                  <el-button link type="success" size="small" @click="openLeaveDecision(row, true)">通过</el-button>
                  <el-button link type="danger" size="small" @click="openLeaveDecision(row, false)">驳回</el-button>
                </template>
                <span v-else>-</span>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <!-- 证明审批 -->
        <el-tab-pane label="证明审批" name="certificate">
          <div class="tab-toolbar">
            <el-select v-model="certStatus" clearable placeholder="全部状态" style="width: 140px" @change="loadCerts">
              <el-option label="待审批" value="PENDING" />
              <el-option label="已开具" value="ISSUED" />
              <el-option label="已驳回" value="REJECTED" />
            </el-select>
            <el-button @click="loadCerts">刷新</el-button>
            <span class="toolbar-hint">共 {{ certRows.length }} 条</span>
          </div>
          <el-table :data="certRows" stripe v-loading="certLoading" empty-text="暂无证明审批记录">
            <el-table-column label="申请人" min-width="150">
              <template #default="{ row }">
                <div class="emp-cell">
                  <span class="emp-name">{{ row.employeeName }}</span>
                  <span class="emp-meta">{{ row.employeeNo }} · {{ row.department }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="typeText" label="证明类型" width="100" />
            <el-table-column prop="purpose" label="用途" min-width="160" show-overflow-tooltip />
            <el-table-column label="状态" width="95" align="center">
              <template #default="{ row }"><StatusTag :status="row.status" /></template>
            </el-table-column>
            <el-table-column prop="certificateNo" label="证明编号" width="160">
              <template #default="{ row }">{{ row.certificateNo || '-' }}</template>
            </el-table-column>
            <el-table-column prop="validUntil" label="有效期至" width="110">
              <template #default="{ row }">{{ row.validUntil || '-' }}</template>
            </el-table-column>
            <el-table-column label="审批意见" min-width="130" show-overflow-tooltip>
              <template #default="{ row }">{{ row.approverComment || '-' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="160" fixed="right">
              <template #default="{ row }">
                <el-button v-if="row.status === 'ISSUED'" link type="primary" size="small" @click="downloadCert(row)">下载</el-button>
                <template v-if="row.canDecide">
                  <el-button link type="success" size="small" @click="openCertDecision(row, true)">通过</el-button>
                  <el-button link type="danger" size="small" @click="openCertDecision(row, false)">驳回</el-button>
                </template>
                <span v-if="!row.canDecide && row.status !== 'ISSUED'">-</span>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </div>

    <!-- 请假审批弹窗 -->
    <el-dialog v-model="leaveDecisionVisible" :title="leaveApproved ? '通过请假申请' : '驳回请假申请'" width="480px">
      <div class="decision-summary" v-if="currentLeave">
        <b>{{ currentLeave.employeeName }}</b> · {{ currentLeave.type }} · {{ currentLeave.days }} 天
        <div class="summary-sub">{{ fmtDateTime(currentLeave.startTime) }} ~ {{ fmtDateTime(currentLeave.endTime) }}</div>
        <div class="summary-sub">原因：{{ currentLeave.reason }}</div>
      </div>
      <el-form label-width="80px">
        <el-form-item :label="leaveApproved ? '审批意见' : '驳回原因'" :required="!leaveApproved">
          <el-input v-model="leaveComment" type="textarea" :rows="3" maxlength="256" show-word-limit
            :placeholder="leaveApproved ? '默认：同意' : '请填写驳回原因（必填）'" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="leaveDecisionVisible = false">取消</el-button>
        <el-button :type="leaveApproved ? 'success' : 'danger'" :loading="submitting" @click="submitLeaveDecision">
          {{ leaveApproved ? '确认通过' : '确认驳回' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 证明审批弹窗 -->
    <el-dialog v-model="certDecisionVisible" :title="certApproved ? '开具证明申请' : '驳回证明申请'" width="480px">
      <div class="decision-summary" v-if="currentCert">
        <b>{{ currentCert.employeeName }}</b> · {{ currentCert.typeText }}
        <div class="summary-sub">用途：{{ currentCert.purpose }}</div>
        <div class="summary-sub">通过后自动生成证明编号，有效期 3 个月，可由本人下载。</div>
      </div>
      <el-form label-width="80px">
        <el-form-item :label="certApproved ? '审批意见' : '驳回原因'" :required="!certApproved">
          <el-input v-model="certComment" type="textarea" :rows="3" maxlength="256" show-word-limit
            :placeholder="certApproved ? '默认：同意' : '请填写驳回原因（必填）'" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="certDecisionVisible = false">取消</el-button>
        <el-button :type="certApproved ? 'success' : 'danger'" :loading="certSubmitting" @click="submitCertDecision">
          {{ certApproved ? '确认开具' : '确认驳回' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import StatusTag from '@/components/StatusTag.vue'
import { approvalApi } from '@/api'
import type { LeaveItem } from '@/types'

const activeTab = ref('leave')
const leaveRows = ref<LeaveItem[]>([])
const leaveLoading = ref(false)
const leaveStatus = ref('PENDING')
const leaveDecisionVisible = ref(false)
const leaveApproved = ref(true)
const leaveComment = ref('')
const currentLeave = ref<LeaveItem | null>(null)
const submitting = ref(false)

const certRows = ref<any[]>([])
const certLoading = ref(false)
const certStatus = ref('PENDING')
const certDecisionVisible = ref(false)
const certApproved = ref(true)
const certComment = ref('')
const currentCert = ref<any>(null)
const certSubmitting = ref(false)

function fmtDateTime(t: string | null) {
  return t ? t.replace('T', ' ').slice(0, 16) : '-'
}

async function loadLeaves() {
  leaveLoading.value = true
  try {
    leaveRows.value = await approvalApi.leaves(leaveStatus.value || undefined)
  } finally {
    leaveLoading.value = false
  }
}

async function loadCerts() {
  certLoading.value = true
  try {
    certRows.value = await approvalApi.certificates(certStatus.value || undefined)
  } finally {
    certLoading.value = false
  }
}

function onTabChange(name: string | number) {
  if (name === 'certificate') loadCerts()
  else loadLeaves()
}

function openLeaveDecision(row: LeaveItem, approved: boolean) {
  currentLeave.value = row
  leaveApproved.value = approved
  leaveComment.value = approved ? '同意' : ''
  leaveDecisionVisible.value = true
}

async function submitLeaveDecision() {
  if (!currentLeave.value || submitting.value) return
  const comment = leaveComment.value.trim()
  if (!leaveApproved.value && !comment) {
    ElMessage.warning('驳回申请时请填写审批意见')
    return
  }
  submitting.value = true
  try {
    if (leaveApproved.value) {
      await approvalApi.approve(currentLeave.value.id, comment)
    } else {
      await approvalApi.reject(currentLeave.value.id, comment)
    }
    ElMessage.success(leaveApproved.value ? '已通过申请' : '已驳回申请')
    leaveDecisionVisible.value = false
    await loadLeaves()
  } finally {
    submitting.value = false
  }
}

function openCertDecision(row: any, approved: boolean) {
  currentCert.value = row
  certApproved.value = approved
  certComment.value = approved ? '同意' : ''
  certDecisionVisible.value = true
}

async function submitCertDecision() {
  if (!currentCert.value || certSubmitting.value) return
  const comment = certComment.value.trim()
  if (!certApproved.value && !comment) {
    ElMessage.warning('驳回证明申请时请填写审批意见')
    return
  }
  certSubmitting.value = true
  try {
    if (certApproved.value) {
      await approvalApi.approveCertificate(currentCert.value.id, comment)
    } else {
      await approvalApi.rejectCertificate(currentCert.value.id, comment)
    }
    ElMessage.success(certApproved.value ? '证明已开具' : '已驳回申请')
    certDecisionVisible.value = false
    await loadCerts()
  } finally {
    certSubmitting.value = false
  }
}

async function downloadCert(row: any) {
  const blob = await approvalApi.downloadCertificate(row.id)
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `${row.typeText || '证明'}-${row.employeeName || '员工'}.html`
  a.click()
  URL.revokeObjectURL(url)
}

onMounted(loadLeaves)
</script>

<style scoped>
.tab-toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.toolbar-hint {
  font-size: 12px;
  color: var(--hrms-text-3);
}

.emp-cell {
  display: flex;
  flex-direction: column;
  line-height: 1.35;
}

.emp-name {
  font-weight: 600;
}

.emp-meta {
  font-size: 12px;
  color: var(--hrms-text-3);
}

.decision-summary {
  background: var(--hrms-primary-bg);
  border-radius: 8px;
  padding: 12px 14px;
  margin-bottom: 14px;
  font-size: 14px;
  line-height: 1.7;
}

.summary-sub {
  font-size: 12px;
  color: var(--hrms-text-3);
}
</style>
