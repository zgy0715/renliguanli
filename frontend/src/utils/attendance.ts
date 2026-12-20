export function attendanceStats(records: { status: string }[]) {
  const present = records.filter(r => ['NORMAL', 'LATE', 'EARLY', 'FIELD'].includes(r.status)).length
  const absent = records.filter(r => r.status === 'ABSENT').length
  return { present, rate: present + absent ? Math.round(present * 1000 / (present + absent)) / 10 : 0 }
}
