<template>
  <div class="page-container">
    <div class="page-header">
      <div>
        <h2 class="page-title">员工自助</h2>
        <p class="page-subtitle">档案 · 考勤 · 工资条 · 假期 · 证明 · 一站式自助</p>
      </div>
    </div>

    <!-- 顶部个人信息卡 -->
    <div class="hrms-card profile-banner">
      <el-avatar :size="64" :style="{ background: avatarColor(profile.id) }">{{ profile.name?.charAt(0) }}</el-avatar>
      <div class="profile-info">
        <div class="profile-name">{{ profile.name }} <el-tag size="small" effect="light">{{ levelText(profile.level) }}</el-tag></div>
        <div class="profile-meta">{{ profile.employeeNo }} · {{ profile.department }} · {{ profile.position }}</div>
        <div class="profile-tags">
          <el-tag v-for="t in (profile.tags || '').split(',').filter(Boolean)" :key="t" size="small" effect="plain" class="p-tag">{{ t }}</el-tag>
        </div>
      </div>
      <div class="profile-stat">
        <div class="p-stat-item">
          <div class="p-stat-value">{{ profile.hireDate }}</div>
          <div class="p-stat-label">入职日期</div>
        </div>
        <div class="p-stat-item">
          <div class="p-stat-value">{{ profile.gridCell }}</div>
          <div class="p-stat-label">九宫格定位</div>
        </div>
        <div class="p-stat-item">
          <div class="p-stat-value">{{ statusText(profile.status) }}</div>
          <div class="p-stat-label">在职状态</div>
        </div>
      </div>
    </div>

    <el-tabs v-model="activeTab" class="self-tabs">
      <!-- 假期余额 -->
      <el-tab-pane label="假期余额" name="leave">
        <div class="hrms-card">
          <el-row :gutter="16">
            <el-col :span="6" v-for="l in leaveItems" :key="l.key">
              <div class="leave-card">
                <div class="leave-name">{{ l.label }}</div>
                <div class="leave-remain">{{ l.remain }}<span class="leave-unit">天</span></div>
                <el-progress :percentage="l.usedRate" :stroke-width="8" :color="l.remain > 0 ? '#2f6bf0' : '#f53f3f'" />
                <div class="leave-detail">已用 {{ l.used }} / 共 {{ l.total }}</div>
              </div>
            </el-col>
          </el-row>
        </div>
      </el-tab-pane>

      <!-- 我的请假 -->
      <el-tab-pane label="我的请假" name="leaves">
        <div class="hrms-card">
          <div class="tab-toolbar">
            <el-button type="primary" :icon="Plus" @click="openLeaveDialog">申请请假</el-button>
            <span class="toolbar-hint">提交后由直属上级或 HR 审批；待审批申请会占用对应日期，避免重复申请</span>
          </div>
          <el-table :data="leaves" stripe v-loading="leaveLoading" empty-text="暂无请假申请">
            <el-table-column prop="type" label="类型" width="90" />
            <el-table-column label="开始时间" width="150">
              <template #default="{ row }">{{ fmtDateTime(row.startTime) }}</template>
            </el-table-column>
            <el-table-column label="结束时间" width="150">
              <template #default="{ row }">{{ fmtDateTime(row.endTime) }}</template>
            </el-table-column>
            <el-table-column prop="days" label="天数" width="80" align="center" />
            <el-table-column prop="reason" label="原因" min-width="160" show-overflow-tooltip />
            <el-table-column prop="approverName" label="审批人" width="100" />
            <el-table-column prop="status" label="状态" width="100" align="center">
              <template #default="{ row }"><StatusTag :status="row.status" /></template>
            </el-table-column>
            <el-table-column label="审批意见" min-width="140" show-overflow-tooltip>
              <template #default="{ row }">{{ row.approverComment || '-' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="90" fixed="right">
              <template #default="{ row }">
                <el-button v-if="row.status === 'PENDING'" link type="danger" size="small" @click="cancelLeave(row)">撤回</el-button>
                <span v-else>-</span>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <!-- 我的考勤 -->
      <el-tab-pane label="我的考勤" name="attendance">
        <div class="hrms-card">
          <div class="tab-toolbar">
            <el-date-picker v-model="attMonth" type="month" value-format="YYYY-MM" :clearable="false" @change="loadAttendance" />
            <el-button :icon="Download" @click="exportAttendance">导出打卡记录</el-button>
          </div>
          <el-table :data="attRows" stripe size="default">
            <el-table-column prop="workDate" label="日期" width="120" />
            <el-table-column label="星期" width="90">
              <template #default="{ row }">{{ weekday(row.workDate) }}</template>
            </el-table-column>
            <el-table-column prop="checkIn" label="上班打卡" width="110">
              <template #default="{ row }">{{ row.checkIn || '-' }}</template>
            </el-table-column>
            <el-table-column prop="checkOut" label="下班打卡" width="110">
              <template #default="{ row }">{{ row.checkOut || '-' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="100" align="center">
              <template #default="{ row }"><StatusTag :status="row.status" /></template>
            </el-table-column>
            <el-table-column prop="overtimeHours" label="加班(h)" width="90" align="center">
              <template #default="{ row }">{{ row.overtimeHours ?? '-' }}</template>
            </el-table-column>
            <el-table-column prop="remark" label="备注" min-width="140" />
          </el-table>
          <div class="att-summary" v-if="attRows.length">
            <span>本月出勤 <b>{{ attRows.length }}</b> 天</span>
            <span>迟到 <b class="c-warn">{{ countStatus('LATE') }}</b> 次</span>
            <span>早退 <b class="c-warn">{{ countStatus('EARLY') }}</b> 次</span>
            <span>缺勤 <b class="c-bad">{{ countStatus('ABSENT') }}</b> 次</span>
            <span>出勤率 <b>{{ attRate }}%</b></span>
          </div>
        </div>
      </el-tab-pane>

      <!-- 我的工资条 -->
      <el-tab-pane label="我的工资条" name="payslips">
        <div class="hrms-card">
          <el-table :data="payslips" stripe>
            <el-table-column prop="month" label="月份" width="120" />
            <el-table-column label="应发" width="130" align="right">
              <template #default="{ row }">{{ money(row.gross) }}</template>
            </el-table-column>
            <el-table-column label="实发" width="130" align="right">
              <template #default="{ row }"><span class="c-green">{{ money(row.net) }}</span></template>
            </el-table-column>
            <el-table-column prop="status" label="状态" width="100" align="center">
              <template #default="{ row }"><StatusTag :status="row.status" /></template>
            </el-table-column>
            <el-table-column prop="payDate" label="发放日期" width="120" />
            <el-table-column label="操作" width="100">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openPayslip(row)">查看明细</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <!-- 我的绩效 -->
      <el-tab-pane label="我的绩效" name="performance">
        <div class="hrms-card">
          <el-table :data="myPerf" stripe>
            <el-table-column prop="period" label="考核周期" width="140" />
            <el-table-column prop="mode" label="考核模式" width="110" />
            <el-table-column prop="score" label="得分" width="100">
              <template #default="{ row }"><b>{{ row.score }}</b></template>
            </el-table-column>
            <el-table-column label="评级" width="90" align="center">
              <template #default="{ row }"><StatusTag :status="row.rating" /></template>
            </el-table-column>
            <el-table-column prop="interviewNote" label="面谈记录" min-width="220" show-overflow-tooltip />
          </el-table>
        </div>
      </el-tab-pane>

      <!-- 电子证明 -->
      <el-tab-pane label="电子证明" name="certificates">
        <div class="hrms-card">
          <div class="tab-toolbar">
            <el-button type="primary" :icon="Plus" @click="certVisible = true">申请证明</el-button>
          </div>
          <el-table :data="certificates" stripe empty-text="暂无证明申请">
            <el-table-column label="类型" width="120">
              <template #default="{ row }">{{ certType(row.type) }}</template>
            </el-table-column>
            <el-table-column prop="purpose" label="用途" min-width="160" show-overflow-tooltip />
            <el-table-column prop="status" label="状态" width="100" align="center">
              <template #default="{ row }"><StatusTag :status="row.status" /></template>
            </el-table-column>
            <el-table-column prop="certificateNo" label="证明编号" width="160">
              <template #default="{ row }">{{ row.certificateNo || '-' }}</template>
            </el-table-column>
            <el-table-column prop="validUntil" label="有效期至" width="110">
              <template #default="{ row }">{{ row.validUntil || '-' }}</template>
            </el-table-column>
            <el-table-column prop="approverComment" label="审批意见" min-width="140" show-overflow-tooltip>
              <template #default="{ row }">{{ row.approverComment || '-' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="100" fixed="right">
              <template #default="{ row }">
                <el-button v-if="row.status === 'ISSUED'" link type="primary" size="small" @click="downloadCert(row)">下载</el-button>
                <span v-else>-</span>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>
    </el-tabs>

    <!-- 申请证明 -->
    <el-dialog v-model="certVisible" title="申请电子证明" width="480px">
      <el-form label-width="80px">
        <el-form-item label="证明类型">
          <el-select v-model="certForm.type" style="width: 100%">
            <el-option label="在职证明" value="EMPLOYMENT" />
            <el-option label="收入证明" value="INCOME" />
          </el-select>
        </el-form-item>
        <el-form-item label="用途">
          <el-input v-model="certForm.purpose" placeholder="如：购房贷款、签证办理等" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="certVisible = false">取消</el-button>
        <el-button type="primary" @click="applyCert">提交申请</el-button>
      </template>
    </el-dialog>

    <!-- 工资条明细 -->
    <el-dialog v-model="payslipVisible" :title="`工资条明细 · ${payslipDetail.month || ''}`" width="560px">
      <div class="payslip-meta">
        <span>核算月份：<b>{{ payslipDetail.month || '-' }}</b></span>
        <span>状态：<StatusTag :status="payslipDetail.status" /></span>
        <span>规则版本：<b>{{ payslipDetail.ruleVersion || '-' }}</b></span>
        <span>发放日期：<b>{{ payslipDetail.payDate || '-' }}</b></span>
      </div>
      <div class="payslip-section-title">应发项</div>
      <div class="payslip-grid">
        <div v-for="it in payslipEarnings" :key="it.label" class="payslip-cell">
          <span>{{ it.label }}</span><b>{{ money(it.value) }}</b>
        </div>
      </div>
      <div class="payslip-total">应发合计 <b>{{ money(payslipDetail.gross) }}</b></div>
      <div class="payslip-section-title">扣减项</div>
      <div class="payslip-grid">
        <div v-for="it in payslipDeductions" :key="it.label" class="payslip-cell">
          <span>{{ it.label }}</span><b>{{ money(it.value) }}</b>
        </div>
      </div>
      <div class="payslip-total">扣减合计 <b>{{ money(payslipDetail.deductionTotal) }}</b></div>
      <div class="payslip-net">实发合计 <b>{{ money(payslipDetail.net) }}</b></div>
      <div v-if="payslipDetail.calcDetail" class="payslip-snapshot">核算快照：{{ payslipDetail.calcDetail }}</div>
      <template #footer><el-button type="primary" @click="payslipVisible = false">关闭</el-button></template>
    </el-dialog>

    <!-- 申请请假 -->
    <el-dialog v-model="leaveVisible" title="申请请假" width="520px">
      <el-form label-width="84px">
        <el-form-item label="请假类型" required>
          <el-select v-model="leaveForm.type" style="width: 100%">
            <el-option v-for="t in leaveTypes" :key="t" :label="t" :value="t" />
          </el-select>
        </el-form-item>
        <el-form-item label="请假日期" required>
          <el-date-picker
            v-model="leaveForm.range"
            type="daterange"
            value-format="YYYY-MM-DD"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="请假原因" required>
          <el-input v-model="leaveForm.reason" type="textarea" :rows="3" maxlength="256" show-word-limit placeholder="请说明请假原因" />
        </el-form-item>
        <div class="leave-tip">系统按自然日计算天数（含首尾），并校验额度及与已有待审批/已通过申请是否重叠。</div>
      </el-form>
      <template #footer>
        <el-button @click="leaveVisible = false">取消</el-button>
        <el-button type="primary" :loading="leaveSubmitting" @click="submitLeave">提交申请</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Download, Plus } from '@element-plus/icons-vue'
import StatusTag from '@/components/StatusTag.vue'
import { selfServiceApi } from '@/api'

const activeTab = ref('leave')
const profile = ref<any>({})
const leave = ref<any>({})
const attRows = ref<any[]>([])
// 本地时区月份（toISOString 为 UTC，东八区月初会错一天）
const attNow = new Date()
const attMonth = ref(`${attNow.getFullYear()}-${String(attNow.getMonth() + 1).padStart(2, '0')}`)
const payslips = ref<any[]>([])
const payslipVisible = ref(false)
const payslipDetail = ref<Record<string, any>>({})
const payslipEarnings = computed(() => {
  const d = payslipDetail.value
  return [
    { label: '基本工资', value: d.baseSalary },
    { label: '岗位工资', value: d.positionSalary },
    { label: '绩效工资', value: d.performanceSalary },
    { label: '技能/补贴', value: d.allowance },
    { label: '加班费', value: d.overtimePay },
    { label: '奖金', value: d.bonus },
  ]
})
const payslipDeductions = computed(() => {
  const d = payslipDetail.value
  return [
    { label: '养老', value: d.socialPension },
    { label: '医疗', value: d.socialMedical },
    { label: '失业', value: d.socialUnemployment },
    { label: '公积金', value: d.housingFund },
    { label: '个税', value: d.tax },
    { label: '其他扣款', value: d.deduction },
  ]
})
const myPerf = ref<any[]>([])
const certificates = ref<any[]>([])
const certVisible = ref(false)
const certForm = reactive({ type: 'EMPLOYMENT', purpose: '' })
const leaves = ref<any[]>([])
const leaveLoading = ref(false)
const leaveVisible = ref(false)
const leaveSubmitting = ref(false)
const leaveTypes = ['年假', '事假', '病假', '婚假', '产假', '调休']
const leaveForm = reactive({ type: '年假', range: [] as string[], reason: '' })

const leaveItems = computed(() => {
  const breakdown: Record<string, any> = {}
  for (const d of leave.value.breakdown || []) breakdown[d.type] = d
  const pick = (type: string, total: number, used: number) => {
    const d = breakdown[type]
    return d ? [Number(d.total) || 0, Number(d.used) || 0, Number(d.remain) || 0] : [total, used, Math.max(0, total - used)]
  }
  const stat = (key: string, label: string, vals: number[]) => {
    const total = Math.max(0, vals[0])
    const used = Math.min(total, Math.max(0, vals[1]))
    const remain = Math.max(0, vals[2])
    return {
      key,
      label,
      total,
      used,
      remain,
      usedRate: total > 0 ? Math.min(100, Math.round((used / total) * 100)) : 0,
    }
  }
  return [
    stat('annual', '年假', pick('年假', Number(leave.value.annualLeaveTotal) || 0, Number(leave.value.annualLeaveUsed) || 0)),
    stat('sick', '病假', pick('病假', Number(leave.value.sickLeave) || 0, Number(leave.value.sickLeaveUsed) || 0)),
    stat('personal', '事假', pick('事假', Number(leave.value.personalLeave) || 0, Number(leave.value.personalLeaveUsed) || 0)),
    stat('comp', '调休', pick('调休', Number(leave.value.compTime) || 0, Number(leave.value.compTimeUsed) || 0)),
  ]
})

const attRate = computed(() => {
  if (!attRows.value.length) return 0
  const normal = attRows.value.filter((r) => r.status === 'NORMAL').length
  return Math.round((normal / attRows.value.length) * 100)
})

function levelText(l: string) {
  return l ? `职级 ${l}` : ''
}
function statusText(s: string) {
  return { ACTIVE: '在职', PROBATION: '试用', LEFT: '离职' }[s] || s
}
function weekday(d: string) {
  return ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][new Date(d).getDay()]
}
function certType(t: string) {
  return { EMPLOYMENT: '在职证明', INCOME: '收入证明' }[t] || t
}
function countStatus(s: string) {
  return attRows.value.filter((r) => r.status === s).length
}
function money(v: number) {
  return (v ?? 0).toLocaleString()
}
function avatarColor(id: number) {
  const colors = ['#2f6bf0', '#23c17f', '#f59f00', '#7b61ff', '#f53f3f', '#00b8d9']
  return colors[(id || 0) % colors.length]
}

function fmtDateTime(t: string) {
  return t ? t.replace('T', ' ').slice(0, 16) : '-'
}

async function loadLeaves() {
  leaveLoading.value = true
  try {
    leaves.value = await selfServiceApi.leaves()
  } finally {
    leaveLoading.value = false
  }
}

async function refreshBalance() {
  leave.value = await selfServiceApi.leaveBalance()
}

function openLeaveDialog() {
  leaveForm.type = '年假'
  leaveForm.range = []
  leaveForm.reason = ''
  leaveVisible.value = true
}

async function submitLeave() {
  if (leaveSubmitting.value) return
  if (!leaveForm.range || leaveForm.range.length !== 2) {
    ElMessage.warning('请选择请假日期')
    return
  }
  if (!leaveForm.reason.trim()) {
    ElMessage.warning('请填写请假原因')
    return
  }
  leaveSubmitting.value = true
  try {
    await selfServiceApi.applyLeave({
      type: leaveForm.type,
      startTime: `${leaveForm.range[0]}T09:00:00`,
      endTime: `${leaveForm.range[1]}T18:00:00`,
      reason: leaveForm.reason.trim(),
    })
    ElMessage.success('请假申请已提交')
    leaveVisible.value = false
    await Promise.all([loadLeaves(), refreshBalance()])
  } finally {
    leaveSubmitting.value = false
  }
}

async function cancelLeave(row: any) {
  try {
    await ElMessageBox.confirm(`确认撤回 ${row.type} 申请（${row.days} 天）？撤回后不可恢复。`, '撤回申请', { type: 'warning' })
  } catch {
    return
  }
  await selfServiceApi.cancelLeave(row.id)
  ElMessage.success('已撤回')
  await Promise.all([loadLeaves(), refreshBalance()])
}

function exportAttendance() {
  const headers = ['日期', '上班打卡', '下班打卡', '状态', '加班小时']
  const lines = attRows.value.map((r) => [r.workDate, r.checkIn || '', r.checkOut || '', r.status, r.overtimeHours ?? ''].join(','))
  const csv = '﻿' + [headers.join(','), ...lines].join('\n')
  const blob = new Blob([csv], { type: 'text/csv;charset=utf-8' })
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = `考勤记录-${attMonth.value}.csv`
  a.click()
  URL.revokeObjectURL(a.href)
  ElMessage.success('已导出')
}

async function openPayslip(row: any) {
  // 仅查询本人该月明细，不跳转到 ADMIN/HR 专属的薪酬核算页
  payslipDetail.value = await selfServiceApi.payslipDetail(row.month)
  payslipVisible.value = true
}

async function loadAttendance() {
  attRows.value = await selfServiceApi.myAttendance(attMonth.value)
}

async function applyCert() {
  if (!certForm.purpose.trim()) {
    ElMessage.warning('请填写证明用途')
    return
  }
  await selfServiceApi.applyCertificate(certForm.type, certForm.purpose.trim())
  ElMessage.success('申请已提交')
  certVisible.value = false
  certForm.purpose = ''
  certificates.value = await selfServiceApi.certificates()
}

async function downloadCert(row: any) {
  const blob = await selfServiceApi.downloadCertificate(row.id)
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `${certType(row.type)}-${profile.value.name || '员工'}.html`
  a.click()
  URL.revokeObjectURL(url)
}

onMounted(async () => {
  const [p, lb, ps, pf, certs, lv] = await Promise.all([
    selfServiceApi.profile(),
    selfServiceApi.leaveBalance(),
    selfServiceApi.payslips(),
    selfServiceApi.myPerformance(),
    selfServiceApi.certificates(),
    selfServiceApi.leaves(),
  ])
  profile.value = p
  leave.value = lb
  payslips.value = ps
  myPerf.value = pf
  certificates.value = certs
  leaves.value = lv
  await loadAttendance()
})
</script>

<style scoped>
.toolbar-hint {
  font-size: 12px;
  color: var(--hrms-text-3);
  margin-left: 12px;
}

.leave-tip {
  font-size: 12px;
  color: var(--hrms-text-3);
  line-height: 1.6;
  padding-left: 84px;
}

.profile-banner {
  display: flex;
  align-items: center;
  gap: 20px;
  padding: 24px;
  margin-bottom: 16px;
}

.profile-name {
  font-size: 20px;
  font-weight: 700;
  display: flex;
  align-items: center;
  gap: 10px;
}

.profile-meta {
  font-size: 13px;
  color: var(--hrms-text-3);
  margin-top: 6px;
}

.profile-tags {
  margin-top: 8px;
}

.p-tag {
  margin-right: 6px;
}

.profile-stat {
  margin-left: auto;
  display: flex;
  gap: 32px;
}

.p-stat-item {
  text-align: center;
}

.p-stat-value {
  font-size: 16px;
  font-weight: 700;
  color: var(--hrms-text-1);
}

.p-stat-label {
  font-size: 12px;
  color: var(--hrms-text-3);
  margin-top: 4px;
}

.self-tabs {
  background: var(--hrms-card);
  border: 1px solid var(--hrms-border);
  border-radius: 12px;
  padding: 4px 16px 16px;
}

.leave-card {
  border: 1px solid var(--hrms-border);
  border-radius: 10px;
  padding: 16px;
}

.leave-name {
  font-size: 13px;
  color: var(--hrms-text-3);
}

.leave-remain {
  font-size: 30px;
  font-weight: 800;
  color: var(--hrms-text-1);
  margin: 6px 0 10px;
}

.leave-unit {
  font-size: 13px;
  font-weight: 400;
  color: var(--hrms-text-3);
  margin-left: 2px;
}

.leave-detail {
  font-size: 12px;
  color: var(--hrms-text-3);
  margin-top: 6px;
}

.tab-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}

.att-summary {
  display: flex;
  gap: 24px;
  padding: 14px;
  margin-top: 12px;
  background: var(--hrms-bg);
  border-radius: 8px;
  font-size: 13px;
  color: var(--hrms-text-2);
}

.c-green {
  color: var(--hrms-success);
  font-weight: 600;
}

.c-warn {
  color: var(--hrms-warning);
}

.c-bad {
  color: var(--hrms-danger);
}

.payslip-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 24px;
  font-size: 13px;
  color: var(--hrms-text-2);
  margin-bottom: 16px;
}
.payslip-section-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--hrms-text-1);
  margin: 12px 0 8px;
}
.payslip-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 6px 20px;
}
.payslip-cell {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  color: var(--hrms-text-2);
  padding: 5px 8px;
  background: var(--hrms-bg-subtle);
  border-radius: 6px;
}
.payslip-total,
.payslip-net {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  color: var(--hrms-text-2);
  padding: 10px 8px 4px;
}
.payslip-net {
  margin-top: 8px;
  padding: 12px 8px;
  border-top: 1px solid var(--hrms-border);
  font-size: 15px;
  color: var(--hrms-text-1);
}
.payslip-net b {
  color: var(--hrms-success);
  font-size: 18px;
}
.payslip-snapshot {
  margin-top: 12px;
  font-size: 12px;
  color: var(--hrms-text-3);
  line-height: 1.6;
  word-break: break-all;
  white-space: pre-wrap;
}
</style>
