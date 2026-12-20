<template>
    <!-- 工资条抽屉 -->
    <el-drawer v-model="visible" size="440px" :title="`工资条 · ${month}月`">
      <template v-if="payslip">
        <div class="slip-head">
          <div class="slip-emp">{{ payslip.employee.name }}</div>
          <div class="slip-meta">{{ payslip.employee.employeeNo }} · {{ payslip.employee.department }} · {{ payslip.employee.position }}</div>
          <StatusTag :status="payslip.record.status" />
        </div>
        <div class="slip-section">
          <div class="slip-title">应发项</div>
          <div class="slip-row"><span>基本工资</span><span>{{ money(payslip.record.baseSalary) }}</span></div>
          <div class="slip-row"><span>岗位工资</span><span>{{ money(payslip.record.positionSalary) }}</span></div>
          <div class="slip-row"><span>绩效工资</span><span>{{ money(payslip.record.performanceSalary) }}</span></div>
          <div class="slip-row"><span>技能补贴</span><span>{{ money(payslip.record.allowance) }}</span></div>
          <div class="slip-row"><span>加班费</span><span>{{ money(payslip.record.overtimePay) }}</span></div>
          <div class="slip-row"><span>奖金</span><span>{{ money(payslip.record.bonus) }}</span></div>
          <div class="slip-row slip-total"><span>应发合计</span><span>{{ money(payslip.record.grossAmount) }}</span></div>
        </div>
        <div class="slip-section">
          <div class="slip-title">扣减项</div>
          <div class="slip-row"><span>五险（养老）</span><span>-{{ money(payslip.record.socialPension) }}</span></div>
          <div class="slip-row"><span>五险（医疗）</span><span>-{{ money(payslip.record.socialMedical) }}</span></div>
          <div class="slip-row"><span>五险（失业）</span><span>-{{ money(payslip.record.socialUnemployment) }}</span></div>
          <div class="slip-row"><span>公积金</span><span>-{{ money(payslip.record.housingFund) }}</span></div>
          <div class="slip-row"><span>个人所得税</span><span>-{{ money(payslip.record.tax) }}</span></div>
          <div class="slip-row"><span>其他扣款</span><span>-{{ money(payslip.record.deduction) }}</span></div>
          <div class="slip-row slip-total"><span>扣减合计</span><span>{{ money(payslip.record.deductionTotal) }}</span></div>
        </div>
        <div class="slip-net">
          <span>实发工资</span>
          <span class="slip-net-value">¥{{ money(payslip.record.netAmount) }}</span>
        </div>
        <div class="slip-foot">* 本工资条由系统自动生成，如有疑问请联系 HR</div>
      </template>
    </el-drawer>
</template>

<script setup lang="ts">
import StatusTag from '@/components/StatusTag.vue'
import type { PayslipData } from '@/types'
const visible = defineModel<boolean>({ default: false })
defineProps<{ month: string; payslip: PayslipData | null }>()
function money(value: number | null | undefined) {
  return (value ?? 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}
</script>

<style scoped>
.slip-head {
  text-align: center;
  padding-bottom: 16px;
  border-bottom: 1px dashed var(--hrms-border);
  margin-bottom: 8px;
}

.slip-emp {
  font-size: 20px;
  font-weight: 700;
}

.slip-meta {
  font-size: 12px;
  color: var(--hrms-text-3);
  margin: 6px 0;
}

.slip-section {
  margin-bottom: 12px;
}

.slip-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--hrms-primary);
  margin-bottom: 6px;
  padding-left: 8px;
  border-left: 3px solid var(--hrms-primary);
}

.slip-row {
  display: flex;
  justify-content: space-between;
  padding: 6px 12px;
  font-size: 13px;
  color: var(--hrms-text-2);
}

.slip-total {
  border-top: 1px dashed var(--hrms-border);
  font-weight: 600;
  color: var(--hrms-text-1);
}

.slip-net {
  display: flex;
  justify-content: space-between;
  align-items: center;
  background: linear-gradient(135deg, #2f6bf0, #4d8bff);
  color: #fff;
  padding: 14px 20px;
  border-radius: 10px;
  font-size: 15px;
  font-weight: 600;
}

.slip-net-value {
  font-size: 24px;
  font-weight: 800;
}

.slip-foot {
  margin-top: 12px;
  font-size: 12px;
  color: var(--hrms-text-3);
  text-align: center;
}

</style>
