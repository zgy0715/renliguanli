import { test, expect, type Page, type TestInfo } from '@playwright/test'
import { csvCell } from '../src/utils/csv'
import { attendanceStats } from '../src/utils/attendance'
import { currentMonth } from '../src/utils/date'

async function login(page: Page, username: string) {
  await page.goto('/login')
  await page.getByPlaceholder('用户名', { exact: true }).fill(username)
  await page.getByPlaceholder('密码', { exact: true }).fill('123456')
  await page.getByRole('button', { name: '登 录' }).click()
  await expect(page).toHaveURL(/\/dashboard$/)
  await expect(page.locator('.welcome-greet')).toBeVisible()
}
async function shot(page: Page, info: TestInfo, name: string) {
  await page.screenshot({ path: info.outputPath(name + '.png'), fullPage: true, animations: 'disabled' })
}
async function waitForData(page: Page) {
  await expect(page.locator('.el-loading-mask:visible')).toHaveCount(0)
}

test('登录失败保留输入，不重新载入页面', async ({ page }) => {
  await page.goto('/login')
  await page.evaluate(() => { (window as any).__loginVisit = 1 })
  await page.getByPlaceholder('密码', { exact: true }).fill('incorrect-password')
  await page.getByRole('button', { name: '登 录' }).click()
  await expect(page.locator('.el-message')).toContainText('用户名或密码错误')
  await expect(page).toHaveURL(/\/login$/)
  await expect(page.getByPlaceholder('密码', { exact: true })).toHaveValue('incorrect-password')
  expect(await page.evaluate(() => (window as any).__loginVisit)).toBe(1)
})

for (const [role, routes] of [
  ['admin', ['dashboard', 'org', 'personnel/employees', 'attendance', 'payroll', 'performance', 'training', 'recruitment', 'assistant', 'system']],
  ['hr', ['dashboard', 'personnel/employees', 'attendance', 'payroll', 'training', 'recruitment', 'assistant']],
  ['manager1', ['dashboard', 'personnel/employees', 'attendance', 'performance', 'training', 'recruitment', 'assistant']],
  ['employee1', ['dashboard', 'training', 'assistant', 'self-service']],
] as const) {
  test(`${role} 的业务页面可以正常打开`, async ({ page }, info) => {
    const errors: string[] = []
    page.on('pageerror', error => errors.push(error.message))
    page.on('response', response => { if (response.url().includes('/api/') && response.status() >= 400) errors.push(`${response.status()} ${response.url()}`) })
    await login(page, role)
    for (const route of routes) {
      await page.goto('/' + route)
      await expect(page).toHaveURL(new RegExp('/' + route + '$'))
      await expect(page.locator('.layout-main')).not.toBeEmpty()
      await expect(page.locator(route === 'assistant' ? '.assistant-name' : route === 'dashboard' ? '.welcome-greet' : '.page-title')).toBeVisible()
      await waitForData(page)
    }
    expect(errors).toEqual([])
    await shot(page, info, role + '-last-page')
  })
}

test('智能助手能问数、显示图表、追问并恢复历史', async ({ page }, info) => {
  const errors: string[] = []
  page.on('pageerror', error => errors.push(error.message))
  await login(page, 'admin')
  await page.goto('/assistant')
  const input = page.getByPlaceholder('输入你的问题', { exact: false })
  await input.fill('各部门人数')
  await page.getByRole('button', { name: '发送', exact: true }).click()
  await expect(page.locator('.msg-assistant .bubble-text').last()).toContainText('各部门在职人数')
  await expect(page.locator('.bubble-chart canvas').last()).toBeVisible()
  await input.fill('那最多的呢')
  await input.press('Enter')
  await expect(page.locator('.msg-assistant .bubble-text').last()).toContainText('人数最多')
  await page.reload()
  await expect(page.locator('.msg-assistant .bubble-text').last()).toContainText('人数最多')
  expect(errors).toEqual([])
  await shot(page, info, 'assistant')
})

test('员工表单校验、创建、修改、查询和删除新档案', async ({ page }, info) => {
  await login(page, 'hr')
  await page.goto('/personnel/employees')
  await page.getByRole('button', { name: '新增员工', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: '新增员工' })
  await dialog.getByRole('button', { name: '保存', exact: true }).click()
  await expect(dialog).toContainText('请输入姓名')
  await expect(dialog).toContainText('请输入工号')
  await expect(dialog).toContainText('请选择入职日期')
  const name = `验收员工${Date.now()}`
  const formInput = (label: string) => dialog.locator('.el-form-item').filter({ has: page.locator('.el-form-item__label', { hasText: label }) }).locator('input').first()
  await formInput('姓名').fill(name)
  await formInput('工号').fill(`QA-${Date.now()}`)
  await formInput('入职日期').fill('2026-07-01')
  await formInput('入职日期').press('Enter')
  await dialog.getByRole('button', { name: '保存', exact: true }).click()
  await expect(dialog).not.toBeVisible()
  await page.getByPlaceholder('姓名 / 工号 / 手机号').fill(name)
  await page.getByRole('button', { name: '查询', exact: true }).click()
  const row = page.locator('.el-table__body-wrapper tr').filter({ hasText: name })
  await expect(row).toHaveCount(1)
  await row.getByRole('button', { name: '编辑', exact: true }).click()
  const edit = page.getByRole('dialog', { name: '编辑员工' })
  await edit.locator('.el-form-item').filter({ hasText: '手机号' }).locator('input').fill('13800000000')
  await edit.getByRole('button', { name: '保存', exact: true }).click()
  await expect(edit).not.toBeVisible()
  await expect(row).toContainText('在职')
  await shot(page, info, 'employee-created')
  await row.getByRole('button', { name: '删除', exact: true }).click()
  await page.getByRole('button', { name: '确定', exact: true }).click()
  await expect(row).toHaveCount(0)
})

test('页容量从10改为20会加载20行', async ({ page }) => {
  await login(page, 'admin')
  await page.goto('/personnel/employees')
  await expect(page.locator('.el-table__body-wrapper tr')).toHaveCount(10)
  await page.locator('.el-pagination .el-select').click()
  await page.getByRole('option', { name: '20条/页', exact: true }).click()
  await expect(page.locator('.el-table__body-wrapper tr')).toHaveCount(20)
})

test('主管界面隐藏工资和招聘写入操作', async ({ page }) => {
  await login(page, 'manager1')
  await expect(page.locator('.welcome-right').getByRole('button', { name: '薪酬核算' })).toHaveCount(0)
  await page.goto('/personnel/employees')
  await waitForData(page)
  await expect(page.getByRole('columnheader', { name: '月薪(元)' })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '新增员工' })).toHaveCount(0)
  await page.goto('/recruitment')
  await expect(page.locator('.cand-card').first()).toBeVisible()
  await expect(page.locator('.cand-actions')).toHaveCount(0)
})

test('员工在自助页打开本人工资条，无越权跳转', async ({ page }, info) => {
  await login(page, 'employee1')
  await page.goto('/self-service')
  await page.getByRole('tab', { name: '我的工资条', exact: true }).click()
  await page.getByRole('button', { name: '查看明细', exact: true }).first().click()
  await expect(page.locator('.el-drawer .slip-net-value')).toBeVisible()
  await expect(page.locator('.el-drawer .slip-head')).toContainText('已发放')
  await expect(page.locator('.el-drawer')).toContainText('扣减合计')
  await expect(page).toHaveURL(/\/self-service$/)
  await shot(page, info, 'employee-payslip')
})

test('手机上主区域可读，导航可打开并在跳转后关闭', async ({ page }, info) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await login(page, 'admin')
  const bounds = await page.locator('.welcome-banner').boundingBox()
  expect(bounds!.width).toBeGreaterThan(340)
  expect(bounds!.x + bounds!.width).toBeLessThanOrEqual(390)
  await shot(page, info, 'mobile-dashboard')
  await page.getByRole('button', { name: '打开导航', exact: true }).click()
  await expect(page.locator('.nav-backdrop')).toBeVisible()
  await page.getByRole('menuitem', { name: '员工档案', exact: true }).click()
  await expect(page).toHaveURL(/\/personnel\/employees$/)
  await expect(page.locator('.nav-backdrop')).toHaveCount(0)
  expect((await page.locator('.layout-main').boundingBox())!.width).toBeGreaterThan(370)
  await page.getByRole('button', { name: '新增员工', exact: true }).click()
  const dialog = await page.getByRole('dialog', { name: '新增员工' }).boundingBox()
  expect(dialog!.width).toBeLessThanOrEqual(390)
})

test('隐藏和排序偏好按用户保存，可以恢复全部隐藏的组件', async ({ page }) => {
  await login(page, 'admin')
  const userId = await page.evaluate(async () => {
    const r = await fetch('/api/auth/me', { headers: { Authorization: 'Bearer ' + localStorage.getItem('hrms-token') } })
    return (await r.json()).data.id
  })
  await page.evaluate(id => localStorage.setItem(`hrms-widget-order:${id}`, '[]'), userId)
  await page.reload()
  await expect(page.locator('.widget-card')).toHaveCount(0)
  await page.getByRole('button', { name: '恢复默认布局', exact: true }).click()
  await expect(page.locator('.widget-card')).toHaveCount(4)
  await page.evaluate(id => localStorage.setItem(`hrms-widget-order:${id}`, '["todos","headcount"]'), userId)
  await page.reload()
  await expect(page.locator('.widget-title').first()).toContainText('我的待办')
  await expect(page.locator('.widget-card')).toHaveCount(2)
})

test('CSV导出正确转义并阻止表格公式，月份和考勤口径一致', () => {
  expect(csvCell('A,"B\nC')).toBe('"A,""B\nC"')
  expect(csvCell('=1+1')).toBe('"\'=1+1"')
  expect(csvCell(' @SUM(A1)')).toBe('"\' @SUM(A1)"')
  expect(currentMonth(new Date(2026, 6, 1, 0, 30))).toBe('2026-07')
  expect(attendanceStats(['NORMAL', 'LATE', 'EARLY', 'FIELD', 'ABSENT', 'LEAVE'].map(status => ({ status })))).toEqual({ present: 4, rate: 80 })
  expect(attendanceStats([])).toEqual({ present: 0, rate: 0 })
})

test('薪酬确认和发放跨请求持久化，已发放状态不能回退', async ({ request }) => {
  const loginResponse = await request.post('/api/auth/login', { data: { username: 'hr', password: '123456' } })
  const token = (await loginResponse.json()).data.token
  const headers = { Authorization: `Bearer ${token}` }
  const date = new Date()
  const month = currentMonth(new Date(date.getFullYear(), date.getMonth() + 1, 1))
  expect((await request.post('/api/payroll/calculate', { params: { month }, headers })).ok()).toBeTruthy()
  const list = (await (await request.get('/api/payroll/list', { params: { month }, headers })).json()).data.rows
  expect(list.length).toBeGreaterThan(0)
  const url = `/api/payroll/records/${list[0].id}/status`
  expect((await request.put(url, { params: { status: 'PAID' }, headers })).status()).toBe(409)
  expect((await request.put(url, { params: { status: 'CONFIRMED' }, headers })).status()).toBe(200)
  expect((await request.put(url, { params: { status: 'PAID' }, headers })).status()).toBe(200)
  expect((await request.put(url, { params: { status: 'DRAFT' }, headers })).status()).toBe(409)
  const slip = (await (await request.get('/api/payroll/payslip', { params: { month, employeeId: list[0].employeeId }, headers })).json()).data.record
  expect(slip.status).toBe('PAID')
  expect(slip.payDate).toMatch(/^\d{4}-\d{2}-\d{2}$/)
})

test('全局搜索在员工列表内仍能打开不在当前页的档案', async ({ page }) => {
  await login(page, 'admin')
  await page.goto('/personnel/employees')
  await expect(page.locator('.el-table__body-wrapper tr')).toHaveCount(10)
  await page.keyboard.press('Control+k')
  const search = page.getByPlaceholder('搜索员工姓名、工号、功能入口...')
  await expect(search).toBeVisible()
  await search.fill('E1001')
  const result = page.locator('.global-search-panel .result-item').filter({ hasText: 'E1001' })
  await expect(result).toHaveCount(1)
  await result.click()
  await expect(page.locator('.el-drawer')).toContainText('E1001')
})

test('较慢的旧查询不会覆盖最新查询结果', async ({ page }) => {
  await login(page, 'admin')
  await page.goto('/personnel/employees')
  await expect(page.locator('.el-table__body-wrapper tr')).toHaveCount(10)
  let releaseSlow!: () => void
  let slowReceived!: () => void
  const slowStarted = new Promise<void>(resolve => { slowReceived = resolve })
  const slowGate = new Promise<void>(resolve => { releaseSlow = resolve })
  await page.route('**/api/employees?**', async route => {
    const keyword = new URL(route.request().url()).searchParams.get('keyword')
    if (!['slow-query', 'fast-query'].includes(keyword || '')) return route.continue()
    if (keyword === 'slow-query') { slowReceived(); await slowGate }
    await route.fulfill({ json: { code: 0, message: 'ok', data: { total: 1, list: [{ id: 9001, employeeNo: 'QA', name: keyword, status: 'ACTIVE' }] } } })
  })
  const search = page.getByPlaceholder('姓名 / 工号 / 手机号')
  await search.fill('slow-query')
  await page.getByRole('button', { name: '查询', exact: true }).click()
  await slowStarted
  await search.fill('fast-query')
  await page.getByRole('button', { name: '查询', exact: true }).click()
  await expect(page.locator('.emp-name')).toHaveText('fast-query')
  const slowResponse = page.waitForResponse(response => response.url().includes('slow-query'))
  releaseSlow()
  await slowResponse
  await expect(page.locator('.emp-name')).toHaveText('fast-query')
})

test('员工查询失败有错误和重试入口，不保留误导性旧表格', async ({ page }) => {
  const errors: string[] = []
  page.on('pageerror', error => errors.push(error.message))
  await login(page, 'admin')
  await page.goto('/personnel/employees')
  await expect(page.locator('.el-table__body-wrapper tr')).toHaveCount(10)
  await page.route('**/api/employees?**', route => route.fulfill({ status: 500, json: { code: 500, message: '测试服务暂不可用' } }), { times: 1 })
  await page.getByRole('button', { name: '查询', exact: true }).click()
  await expect(page.getByText('加载失败，请重试')).toBeVisible()
  await page.getByRole('button', { name: '重新加载', exact: true }).click()
  await expect(page.locator('.el-table__body-wrapper tr')).toHaveCount(10)
  expect(errors).toEqual([])
})
