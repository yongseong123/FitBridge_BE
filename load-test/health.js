// 상태 확인 주소로 API와 DB 연결을 함께 확인한다. 기능이 생기면 실제 API를 부르는 시나리오를 추가한다.
import http from 'k6/http'
import { check, sleep } from 'k6'

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080'

export const options = {
  stages: [
    { duration: '5s', target: 30 },
    { duration: '20s', target: 30 },
  ],
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<500'],
  },
}

// 서버가 켜질 때까지 기다린다.
export function setup() {
  for (let i = 0; i < 60; i++) {
    if (http.get(`${BASE_URL}/actuator/health`, { responseCallback: null }).status === 200) return
    sleep(1)
  }
  throw new Error('서버가 60초 안에 켜지지 않았습니다.')
}

export default function () {
  const response = http.get(`${BASE_URL}/actuator/health`)
  check(response, { '200 응답': (r) => r.status === 200 })
  sleep(1)
}
