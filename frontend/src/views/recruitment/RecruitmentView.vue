<template>
  <div class="page-container">
    <div class="page-header">
      <div>
        <h2 class="page-title">招聘管理</h2>
        <p class="page-subtitle">候选人全流程跟进 · 各渠道效率透明</p>
      </div>
    </div>

    <!-- 需求列表 -->
    <el-row :gutter="16" class="mb-16">
      <el-col :span="6" v-for="job in jobs" :key="job.id">
        <div class="hrms-card job-card">
          <div class="job-head">
            <span class="job-title">{{ job.title }}</span>
            <el-tag size="small" :type="jobType(job.status)">{{ jobText(job.status) }}</el-tag>
          </div>
          <div class="job-progress">
            <el-progress :percentage="filledRate(job)" :stroke-width="10" :color="job.status === 'FILLED' ? '#23c17f' : '#2f6bf0'" />
          </div>
          <div class="job-meta">已入职 <b>{{ job.filled }}</b> / {{ job.headcount }} 人</div>
        </div>
      </el-col>
    </el-row>

    <!-- 候选人看板 -->
    <div class="hrms-card kanban-card">
      <div class="card-title-row">
        <span class="card-title">候选人漏斗</span>
        <el-radio-group v-model="channelFilter" size="small" @change="loadCandidates">
          <el-radio-button label="">全部渠道</el-radio-button>
          <el-radio-button v-for="c in channels" :key="c" :label="c">{{ c }}</el-radio-button>
        </el-radio-group>
      </div>
      <div class="kanban">
        <div class="kanban-col" v-for="col in kanbanColumns" :key="col.status">
          <div class="kanban-head">
            <span class="kanban-title">{{ col.label }}</span>
            <span class="kanban-count">{{ grouped(col.status).length }}</span>
          </div>
          <div
            class="cand-card"
            v-for="c in grouped(col.status)"
            :key="c.id"
            @click="selectCandidate(c)"
            :class="{ 'cand-card--active': selected?.id === c.id }"
          >
            <div class="cand-top">
              <div class="cand-avatar" :style="{ background: avatarColor(c.id) }">{{ c.name.charAt(0) }}</div>
              <div class="cand-info">
                <div class="cand-name">{{ c.name }}</div>
                <div class="cand-pos">{{ c.position }}</div>
              </div>
              <el-rate :model-value="Math.round((c.resumeScore || 0) / 20)" :max="5" disabled size="small" />
            </div>
            <div class="cand-meta">{{ c.education }} · {{ c.workYears }}年经验 · {{ c.channel }}</div>
            <div class="cand-actions">
              <el-button v-for="a in nextActions[col.status] || []" :key="a.status" link size="small" :type="a.type" @click.stop="moveCandidate(c, a.status)">
                {{ a.label }}
              </el-button>
              <el-button
                v-if="['Offer', '入职'].includes(col.status) && !c.convertedEmployeeId"
                link size="small" type="success" @click.stop="openConvert(c)"
              >转为员工</el-button>
              <el-tag v-if="c.convertedEmployeeId" size="small" type="success" effect="plain" style="margin-left: 4px">已转员工</el-tag>
            </div>
          </div>
          <div class="cand-empty" v-if="!grouped(col.status).length">暂无候选人</div>
        </div>
      </div>
    </div>

    <!-- 候选人详情 -->
    <el-drawer v-model="detailVisible" size="420px" :title="selected?.name || '候选人'">
      <template v-if="selected">
        <div class="cand-detail-head">
          <el-avatar :size="56" :style="{ background: avatarColor(selected.id) }">{{ selected.name.charAt(0) }}</el-avatar>
          <div>
            <div class="cand-detail-name">{{ selected.name }}</div>
            <div class="cand-detail-pos">{{ selected.position }}</div>
          </div>
        </div>
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item label="手机号">{{ selected.phone }}</el-descriptions-item>
          <el-descriptions-item label="邮箱">{{ selected.email }}</el-descriptions-item>
          <el-descriptions-item label="学历">{{ selected.education }}</el-descriptions-item>
          <el-descriptions-item label="工作年限">{{ selected.workYears }} 年</el-descriptions-item>
          <el-descriptions-item label="招聘渠道">{{ selected.channel }}</el-descriptions-item>
          <el-descriptions-item label="申请日期">{{ selected.applyDate }}</el-descriptions-item>
          <el-descriptions-item label="简历评分">{{ selected.resumeScore }} 分</el-descriptions-item>
          <el-descriptions-item label="关联需求">{{ jobTitle(selected.jobId) }}</el-descriptions-item>
          <el-descriptions-item label="关联员工">{{ selected.convertedEmployeeId ? `#${selected.convertedEmployeeId}` : '-' }}</el-descriptions-item>
          <el-descriptions-item label="备注">{{ selected.remark || '-' }}</el-descriptions-item>
        </el-descriptions>
        <el-button style="margin-top: 14px" size="small" @click="openStages(selected)">查看流转记录</el-button>
      </template>
    </el-drawer>

    <!-- 候选人转员工 -->
    <el-dialog v-model="convertVisible" :title="`候选人转为员工 · ${convertCandidate?.name || ''}`" width="600px">
      <el-form label-width="96px">
        <el-row :gutter="16">
          <el-col :span="12"><el-form-item label="工号" required><el-input v-model="convertForm.employeeNo" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="职级">
            <el-select v-model="convertForm.level" style="width: 100%">
              <el-option v-for="l in ['P1','P2','P3','P4','P5','P6','P7','P8','M1','M2','M3']" :key="l" :label="l" :value="l" />
            </el-select>
          </el-form-item></el-col>
          <el-col :span="12"><el-form-item label="部门" required>
            <el-tree-select v-model="convertForm.departmentId" :data="deptTree" :props="{ label: 'name', children: 'children', value: 'id' }" check-strictly style="width: 100%" @change="convertForm.positionId = undefined" />
          </el-form-item></el-col>
          <el-col :span="12"><el-form-item label="岗位" required>
            <el-select v-model="convertForm.positionId" style="width: 100%">
              <el-option v-for="p in positionsFor(convertForm.departmentId)" :key="p.id" :label="p.name" :value="p.id" />
            </el-select>
          </el-form-item></el-col>
          <el-col :span="12"><el-form-item label="直属上级ID"><el-input-number v-model="convertForm.managerId" :min="1" :controls="false" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="基本工资"><el-input-number v-model="convertForm.baseSalary" :min="0" :step="500" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="入职日期" required><el-date-picker v-model="convertForm.hireDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="合同类型">
            <el-select v-model="convertForm.contractType" style="width: 100%">
              <el-option label="固定期限" value="固定期限" /><el-option label="无固定期限" value="无固定期限" /><el-option label="实习" value="实习" />
            </el-select>
          </el-form-item></el-col>
          <el-col :span="12"><el-form-item label="合同到期日"><el-date-picker v-model="convertForm.contractEndDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item></el-col>
        </el-row>
      </el-form>
      <div class="dialog-tip">转为员工将创建员工档案、合同与入职异动记录；同一候选人只能转入一次，并回写关联招聘需求的已入职人数。</div>
      <template #footer>
        <el-button @click="convertVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitConvert">确认转入职</el-button>
      </template>
    </el-dialog>

    <!-- 流转记录 -->
    <el-dialog v-model="stageVisible" :title="`阶段流转记录 · ${stageCandidate?.name || ''}`" width="560px">
      <el-table :data="stageRows" size="small" empty-text="暂无流转记录">
        <el-table-column label="阶段变化" min-width="150">
          <template #default="{ row }">{{ row.fromStatus || '新建' }} → {{ row.toStatus }}</template>
        </el-table-column>
        <el-table-column prop="note" label="说明" min-width="160" show-overflow-tooltip />
        <el-table-column label="时间" width="150">
          <template #default="{ row }">{{ fmtTime(row.createdAt) }}</template>
        </el-table-column>
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { recruitmentApi, orgApi, positionApi } from '@/api'

const jobs = ref<any[]>([])
const candidates = ref<any[]>([])
const allCandidates = ref<any[]>([])
const channelFilter = ref('')
const selected = ref<any>(null)
const detailVisible = ref(false)
const deptTree = ref<any[]>([])
const positions = ref<any[]>([])
const convertVisible = ref(false)
const convertCandidate = ref<any>(null)
const convertForm = reactive<any>({})
const submitting = ref(false)
const stageVisible = ref(false)
const stageCandidate = ref<any>(null)
const stageRows = ref<any[]>([])

function positionsFor(deptId?: number) {
  if (!deptId) return positions.value
  return positions.value.filter((p) => !p.deptId || p.deptId === deptId)
}
function jobTitle(jobId?: number) {
  if (!jobId) return '-'
  const job = jobs.value.find((j) => j.id === jobId)
  return job ? job.title : `#${jobId}`
}
function fmtTime(t: string) {
  return t ? t.replace('T', ' ').slice(0, 16) : '-'
}

const kanbanColumns = [
  { status: '简历筛选', label: '简历筛选', color: '#2f6bf0' },
  { status: '初试', label: '初试' },
  { status: '复试', label: '复试' },
  { status: 'HR面', label: 'HR面' },
  { status: 'Offer', label: 'Offer' },
  { status: '入职', label: '已入职' },
  { status: '淘汰', label: '已淘汰' },
]

const nextActions: Record<string, { status: string; label: string; type: string }[]> = {
  简历筛选: [
    { status: '初试', label: '进入初试', type: 'primary' },
    { status: '淘汰', label: '淘汰', type: 'danger' },
  ],
  初试: [
    { status: '复试', label: '进入复试', type: 'primary' },
    { status: '淘汰', label: '淘汰', type: 'danger' },
  ],
  复试: [
    { status: 'HR面', label: 'HR面', type: 'primary' },
    { status: '淘汰', label: '淘汰', type: 'danger' },
  ],
  HR面: [
    { status: 'Offer', label: '发Offer', type: 'success' },
    { status: '淘汰', label: '淘汰', type: 'danger' },
  ],
  Offer: [
    { status: '淘汰', label: '未入职', type: 'danger' },
  ],
}

const channels = computed(() => [...new Set(allCandidates.value.map((c) => c.channel).filter(Boolean))])

function jobText(s: string) {
  return { OPEN: '招聘中', CLOSED: '已关闭', FILLED: '已满编' }[s] || s
}
function jobType(s: string) {
  return ({ OPEN: 'primary', CLOSED: 'info', FILLED: 'success' } as Record<string, any>)[s] || 'info'
}
function filledRate(job: any) {
  return Math.round(((job.filled || 0) / Math.max(1, job.headcount)) * 100)
}
function grouped(status: string) {
  return candidates.value.filter((c) => c.status === status)
}
function avatarColor(id: number) {
  const colors = ['#2f6bf0', '#23c17f', '#f59f00', '#7b61ff', '#f53f3f', '#00b8d9', '#e864a8']
  return colors[id % colors.length]
}
function selectCandidate(c: any) {
  selected.value = c
  detailVisible.value = true
}
async function moveCandidate(c: any, status: string) {
  if (status === '入职') {
    openConvert(c)
    return
  }
  let note = ''
  if (status === '淘汰') {
    try {
      const res = await ElMessageBox.prompt('请填写淘汰原因', '淘汰候选人', {
        inputPattern: /\S/, inputErrorMessage: '请填写淘汰原因', confirmButtonText: '确认淘汰', cancelButtonText: '取消',
      })
      note = res.value.trim()
    } catch {
      return
    }
  }
  await recruitmentApi.updateStatus(c.id, status, note || undefined)
  ElMessage.success(`已推进至「${status}」`)
  await loadAll()
}

function openConvert(c: any) {
  convertCandidate.value = c
  const today = new Date().toISOString().slice(0, 10)
  Object.assign(convertForm, {
    employeeNo: '', departmentId: undefined, positionId: undefined, managerId: undefined,
    level: 'P2', baseSalary: 8000, hireDate: today, contractType: '固定期限', contractEndDate: '',
  })
  convertVisible.value = true
}

async function submitConvert() {
  if (!convertCandidate.value || submitting.value) return
  const f = convertForm
  if (!f.employeeNo.trim()) return ElMessage.warning('请填写工号')
  if (!f.departmentId) return ElMessage.warning('请选择部门')
  if (!f.positionId) return ElMessage.warning('请选择岗位')
  if (!f.hireDate) return ElMessage.warning('请选择入职日期')
  submitting.value = true
  try {
    await recruitmentApi.convert(convertCandidate.value.id, {
      employeeNo: f.employeeNo.trim(), departmentId: f.departmentId, positionId: f.positionId,
      managerId: f.managerId || null, level: f.level, baseSalary: f.baseSalary, hireDate: f.hireDate,
      contractType: f.contractType, contractEndDate: f.contractEndDate || null,
    })
    ElMessage.success('已转为员工并回写招聘需求')
    convertVisible.value = false
    detailVisible.value = false
    await loadAll()
  } finally {
    submitting.value = false
  }
}

async function openStages(c: any) {
  stageCandidate.value = c
  stageRows.value = await recruitmentApi.stages(c.id)
  stageVisible.value = true
}

async function loadCandidates() {
  candidates.value = await recruitmentApi.candidates({ channel: channelFilter.value || undefined })
}

async function loadAll() {
  const [js, filtered, all] = await Promise.all([
    recruitmentApi.jobs(),
    recruitmentApi.candidates({ channel: channelFilter.value || undefined }),
    recruitmentApi.candidates(),
  ])
  jobs.value = js
  candidates.value = filtered
  allCandidates.value = all
}

onMounted(async () => {
  const [tree, posList] = await Promise.all([orgApi.tree(), positionApi.list()])
  deptTree.value = tree
  positions.value = posList as any[]
  await loadAll()
})
</script>

<style scoped>
.job-card {
  padding: 16px 18px;
}

.job-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.job-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--hrms-text-1);
}

.job-progress {
  margin: 12px 0 6px;
}

.job-meta {
  font-size: 12px;
  color: var(--hrms-text-3);
}

.kanban-card {
  padding: 16px;
}

.card-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--hrms-border);
  margin-bottom: 12px;
}

.card-title {
  font-size: 15px;
  font-weight: 600;
}

.kanban {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 12px;
  overflow-x: auto;
}

.kanban-col {
  background: var(--hrms-bg);
  border-radius: 10px;
  padding: 10px;
  min-width: 140px;
}

.kanban-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 4px 10px;
}

.kanban-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--hrms-text-1);
}

.kanban-count {
  font-size: 12px;
  color: var(--hrms-text-3);
  background: var(--hrms-border);
  border-radius: 10px;
  padding: 1px 8px;
}

.cand-card {
  background: var(--hrms-card);
  border: 1px solid var(--hrms-border);
  border-radius: 8px;
  padding: 10px;
  margin-bottom: 8px;
  cursor: pointer;
  transition: all 0.15s;
}

.cand-card:hover {
  border-color: var(--hrms-primary);
  transform: translateY(-1px);
  box-shadow: var(--hrms-shadow-hover);
}

.cand-card--active {
  border-color: var(--hrms-primary);
  box-shadow: 0 0 0 2px rgba(47, 107, 240, 0.15);
}

.cand-top {
  display: flex;
  align-items: center;
  gap: 8px;
}

.cand-avatar {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 600;
  font-size: 14px;
  flex-shrink: 0;
}

.cand-info {
  flex: 1;
  min-width: 0;
}

.cand-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--hrms-text-1);
}

.cand-pos {
  font-size: 11px;
  color: var(--hrms-text-3);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cand-meta {
  font-size: 11px;
  color: var(--hrms-text-3);
  margin-top: 6px;
}

.cand-actions {
  margin-top: 6px;
  display: flex;
  flex-wrap: wrap;
}

.cand-empty {
  text-align: center;
  font-size: 12px;
  color: var(--hrms-text-4);
  padding: 16px 0;
}

.cand-detail-head {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 16px;
}

.cand-detail-name {
  font-size: 18px;
  font-weight: 700;
}

.cand-detail-pos {
  font-size: 13px;
  color: var(--hrms-text-3);
  margin-top: 4px;
}

.dialog-tip {
  font-size: 12px;
  color: var(--hrms-text-3);
  line-height: 1.6;
  padding-left: 96px;
}
</style>
