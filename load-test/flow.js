// 로그인한 사용자가 실제로 쓰는 흐름을 섞어 보낸다: 미리보기, 주간·월간 통계, 저장, 고치기.
// 한 명당 200일치 기록을 먼저 저장해, 오래 쓴 사용자의 통계를 낸다.
//   STEPS=30          동시 사용자 30명이 1초씩 쉬며 사용
//   STEPS=20,40,80    1초에 시작하는 요청을 단계마다 늘려 한계를 찾음 (MODE=rate)
import http from 'k6/http'
import { check, fail, sleep } from 'k6'
import crypto from 'k6/crypto'
import encoding from 'k6/encoding'
import exec from 'k6/execution'

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080'
const SECRET = __ENV.JWT_SECRET
const USERS = 30
const SAVED_DAYS = 200
const RATE = __ENV.MODE === 'rate'
const STEPS = (__ENV.STEPS || '30').split(',').map(Number)
const SECONDS = Number(__ENV.SECONDS || (RATE ? 15 : 40))
const ACTIONS = ['preview', 'weekly', 'monthly', 'save', 'edit']

const scenarios = {}
const thresholds = { checks: ['rate>0.99'] }
STEPS.forEach((step, i) => {
  const name = `step${step}`
  const startTime = `${i * (SECONDS + 3)}s`
  scenarios[name] = RATE
    ? { executor: 'constant-arrival-rate', rate: step, timeUnit: '1s', duration: `${SECONDS}s`, startTime, preAllocatedVUs: 100, maxVUs: 400, gracefulStop: '3s' }
    : { executor: 'constant-vus', vus: step, duration: `${SECONDS}s`, startTime, gracefulStop: '3s' }
  // 단계별 결과를 요약에 따로 보여준다. 한계를 찾을 때는 실패해도 끝까지 본다.
  const limit = RATE ? 'p(95)<60000' : 'p(95)<500'
  thresholds[`http_req_duration{scenario:${name}}`] = [limit]
  thresholds[`http_req_failed{scenario:${name}}`] = [RATE ? 'rate<=1' : 'rate<0.01']
  thresholds[`http_reqs{scenario:${name}}`] = ['count>0']
  if (!RATE) ACTIONS.forEach((a) => (thresholds[`http_req_duration{scenario:${name},name:${a}}`] = [limit]))
})
export const options = {
  scenarios, thresholds, setupTimeout: '180s',
  summaryTrendStats: ['med', 'p(95)', 'p(99)', 'max'],
}

const base64 = (value) => encoding.b64encode(JSON.stringify(value), 'rawurl')
function params(user, name) {
  const now = Math.floor(Date.now() / 1000)
  const content = `${base64({ alg: 'HS256' })}.${base64({ sub: String(user), iat: now, exp: now + 900 })}`
  const token = `${content}.${crypto.hmac('sha256', SECRET, content, 'base64rawurl')}`
  return { headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` }, tags: { name } }
}

const day = (offset) => new Date(Date.UTC(2026, 11, 28) + offset * 864e5).toISOString().slice(0, 10)
const memo = (from, count) => Array.from({ length: count }, (_, i) =>
  `${day(from - i)}\n벤치프레스\n40kg 10회\n60kg 10회 3세트\n스쿼트 80kg 5회 5세트\n랫풀다운 45kg 12회, 10회, 8회\n러닝 5km 30분\n`).join('\n')
const body = (content) => ({ referenceDate: '2026-12-31', documents: [{ documentId: 'memo', content }], answers: [] })
const post = (path, data, p) => http.post(`${BASE_URL}${path}`, JSON.stringify(data), p)

/** 메모를 해석해 새 기록으로 저장한다. */
function save(user, content) {
  const preview = post('/api/v1/imports/preview', body(content), params(user, 'preview')).json()
  const decisions = preview.sessions.map((s) => ({ sessionKey: s.sessionKey, action: 'CREATE', expectedSessionIds: [] }))
  // 같은 날짜를 먼저 저장한 요청이 있으면 409가 맞다.
  const expected = { responseCallback: http.expectedStatuses(201, 409) }
  return post('/api/v1/imports/commit', { requestId: uuid(), ...body(content), decisions }, { ...params(user, 'save'), ...expected })
}
function uuid() {
  const hex = crypto.md5(`${exec.vu.idInTest}-${exec.vu.iterationInInstance}-${Math.random()}-${Date.now()}`, 'hex')
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-4${hex.slice(13, 16)}-8${hex.slice(17, 20)}-${hex.slice(20)}`
}

export function setup() {
  for (let i = 0; http.get(`${BASE_URL}/api/v1/me`, { ...params(USERS, 'setup'), responseCallback: null }).status !== 200; i++) {
    if (i > 90) fail('서버나 시험용 사용자가 90초 안에 준비되지 않았습니다.')
    sleep(1)
  }
  for (let user = 1; user <= USERS; user++) {
    const saved = http.get(`${BASE_URL}/api/v1/workouts?from=2026-12-28&to=2026-12-28`, params(user, 'setup')).json('sessions')
    if (saved.length === 0 && save(user, memo(0, SAVED_DAYS)).status !== 201) fail('기록을 저장하지 못했습니다.')
  }
}

export default function () {
  // 저장할 날짜가 겹치지 않도록 요청마다 다른 사용자와 날짜를 고른다.
  const n = exec.scenario.iterationInTest
  const user = 1 + (n % USERS)
  const dice = Math.random()
  if (dice < 0.35) {
    check(post('/api/v1/imports/preview', body(memo(0, 5)), params(user, 'preview')), { 미리보기: (r) => r.status === 200 })
  } else if (dice < 0.65) {
    check(http.get(`${BASE_URL}/api/v1/reports/weekly?start=2026-12-21`, params(user, 'weekly')), { '주간 통계': (r) => r.status === 200 })
  } else if (dice < 0.9) {
    check(http.get(`${BASE_URL}/api/v1/reports/monthly?month=2026-12`, params(user, 'monthly')), { '월간 통계': (r) => r.status === 200 })
  } else if (dice < 0.95) {
    // 통계를 내는 기간보다 앞선, 아직 기록이 없는 날짜에 저장한다.
    const offset = -3000 + Math.floor(Math.random() * 2500)
    check(save(user, memo(offset, 1)), { 저장: (r) => r.status === 201 || r.status === 409 })
  } else {
    edit(user)
  }
  if (!RATE) sleep(1)
}

/** 저장된 기록 하나를 읽어 첫 세트의 횟수를 바꾼다. */
function edit(user) {
  const date = day(-Math.floor(Math.random() * 190))
  const list = http.get(`${BASE_URL}/api/v1/workouts?from=${date}&to=${date}`, params(user, 'read'))
  if (!check(list, { '기록 읽기': (r) => r.status === 200 })) return
  const session = list.json('sessions')[0]
  const exercises = session.exercises.map((e, i) => ({
    position: i + 1,
    sets: e.sets.map(({ outcome, reps, durationSeconds, distanceMeters, weight, warmup }) =>
      ({ outcome, reps, durationSeconds, distanceMeters, weight: weight && { value: weight.value, unit: weight.unit }, warmup })),
  }))
  exercises[0].sets[0].reps = 1 + Math.floor(Math.random() * 20)
  const res = http.put(`${BASE_URL}/api/v1/workouts/${session.sessionId}?requestId=${uuid()}`,
    JSON.stringify({ expectedVersion: session.version, exercises }),
    { ...params(user, 'edit'), responseCallback: http.expectedStatuses(204, 409) })
  // 같은 기록을 먼저 고친 요청이 있으면 409가 맞다.
  check(res, { 고치기: (r) => r.status === 204 || r.status === 409 })
}
