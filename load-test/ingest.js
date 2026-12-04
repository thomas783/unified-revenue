// 적재 API(POST /api/v1/revenues) 부하 테스트.
// 과제 샘플(§2)과 같은 필드 구성의 표준 포맷 레코드를 BATCH_SIZE건씩 묶어 보낸다. 키는 모두 새 값이라 CREATED 경로를 잰다.
//
// 환경 변수
//   BASE_URL      적재 API 주소(기본 http://host.docker.internal:8080)
//   BATCH_SIZE    요청 하나에 담는 레코드 수(기본 100, 최대 1,000)
//   VUS           동시 가상 사용자 수(기본 8)
//   DURATION      실행 시간(기본 30s)
//   RATE          0이면 닫힌 모델(VUS명이 쉬지 않고 요청), 양수면 초당 요청 수를 고정한 열린 모델
//   BUSINESSES    사업장 수. business_id를 1~BUSINESSES에서 고른다(기본 300000)
//   CANCEL_RATIO  CANCELED 비율(기본 0.05)
//   RUN_ID        source_txn_id 접두어. 실행마다 바꿔야 키가 겹치지 않는다(기본 현재 시각)
//
// 레코드는 records.js가 만든다. 실행할 때 load-test 디렉터리를 컨테이너에 마운트한다.
import http from 'k6/http';
import { check } from 'k6';
import { kstNow, record } from './records.js';

const BASE_URL = __ENV.BASE_URL || 'http://host.docker.internal:8080';
const BATCH_SIZE = Number(__ENV.BATCH_SIZE || 100);
const VUS = Number(__ENV.VUS || 8);
const DURATION = __ENV.DURATION || '30s';
const RATE = Number(__ENV.RATE || 0);
const BUSINESSES = Number(__ENV.BUSINESSES || 300000);
const CANCEL_RATIO = Number(__ENV.CANCEL_RATIO || 0.05);
const RUN_ID = __ENV.RUN_ID || String(Date.now());

export const options = {
  discardResponseBodies: true,
  summaryTrendStats: ['avg', 'p(50)', 'p(95)', 'p(99)', 'max'],
  scenarios: {
    ingest: RATE > 0
      ? {
        executor: 'constant-arrival-rate',
        rate: RATE,
        timeUnit: '1s',
        duration: DURATION,
        preAllocatedVUs: VUS,
        maxVUs: VUS * 4,
      }
      : { executor: 'constant-vus', vus: VUS, duration: DURATION },
  },
};

export default function () {
  // 영업일과 거래 시각은 KST 기준 오늘·지금이다.
  const { date, time } = kstNow();
  const parts = new Array(BATCH_SIZE);
  for (let i = 0; i < BATCH_SIZE; i++) {
    const businessId = 1 + Math.floor(Math.random() * BUSINESSES);
    parts[i] = record(`${RUN_ID}-${__VU}-${__ITER}-${i}`, businessId, date, time, CANCEL_RATIO);
  }
  const res = http.post(`${BASE_URL}/api/v1/revenues`, `[${parts.join(',')}]`, {
    headers: { 'Content-Type': 'application/json' },
  });
  check(res, { 'status is 200': (r) => r.status === 200 });
}
