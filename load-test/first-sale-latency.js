// 첫 매출 알림 지연(적재 완료 → 콘솔 출력) 측정용 부하.
// 지연은 k6가 아니라 DB의 시각으로 잰다(docs/DESIGN_DECISIONS.md D-06). 이 스크립트는 알림을 만드는 부하만 건다.
//
// 시나리오
//   background  이미 첫 매출 알림이 나간 사업장(1~BUSINESSES)으로 매출을 넣는 배경 부하. BG_RATE 요청/초, 요청당 BATCH_SIZE건
//   first_sale  새 사업장(FIRST_BASE부터 차례로)의 첫 매출. FIRST_RATE 요청/초, 요청당 FIRST_BATCH건이고 레코드 하나가 알림 하나를 만든다
//
// 환경 변수
//   BASE_URL, DURATION(기본 60s), RUN_ID(실행마다 바꿈)
//   BG_RATE(기본 0이면 배경 부하 없음), BATCH_SIZE(기본 100), BUSINESSES(기본 300000)
//   FIRST_RATE(기본 100), FIRST_BATCH(기본 1), FIRST_BASE(기본 10000000)
import http from 'k6/http';
import exec from 'k6/execution';
import { check } from 'k6';
import { kstNow, record } from './records.js';

const BASE_URL = __ENV.BASE_URL || 'http://host.docker.internal:8080';
const DURATION = __ENV.DURATION || '60s';
const RUN_ID = __ENV.RUN_ID || String(Date.now());
const BG_RATE = Number(__ENV.BG_RATE || 0);
const BATCH_SIZE = Number(__ENV.BATCH_SIZE || 100);
const BUSINESSES = Number(__ENV.BUSINESSES || 300000);
const FIRST_RATE = Number(__ENV.FIRST_RATE || 100);
const FIRST_BATCH = Number(__ENV.FIRST_BATCH || 1);
const FIRST_BASE = Number(__ENV.FIRST_BASE || 10000000);

const scenarios = {
  first_sale: {
    executor: 'constant-arrival-rate',
    exec: 'firstSale',
    rate: FIRST_RATE,
    timeUnit: '1s',
    duration: DURATION,
    preAllocatedVUs: 50,
    maxVUs: 400,
  },
};
if (BG_RATE > 0) {
  scenarios.background = {
    executor: 'constant-arrival-rate',
    exec: 'background',
    rate: BG_RATE,
    timeUnit: '1s',
    duration: DURATION,
    preAllocatedVUs: 40,
    maxVUs: 160,
  };
}

export const options = {
  discardResponseBodies: true,
  summaryTrendStats: ['avg', 'p(50)', 'p(95)', 'p(99)', 'max'],
  scenarios,
};

function post(parts) {
  const res = http.post(`${BASE_URL}/api/v1/revenues`, `[${parts.join(',')}]`, {
    headers: { 'Content-Type': 'application/json' },
  });
  check(res, { 'status is 200': (r) => r.status === 200 });
}

export function background() {
  const { date, time } = kstNow();
  const parts = new Array(BATCH_SIZE);
  for (let i = 0; i < BATCH_SIZE; i++) {
    const businessId = 1 + Math.floor(Math.random() * BUSINESSES);
    parts[i] = record(`${RUN_ID}-bg-${__VU}-${__ITER}-${i}`, businessId, date, time, 0.05);
  }
  post(parts);
}

// 사업장마다 첫 승인 하나만 보내므로 레코드 하나가 알림 대기 행 하나를 만든다.
export function firstSale() {
  const { date, time } = kstNow();
  const first = FIRST_BASE + exec.scenario.iterationInTest * FIRST_BATCH;
  const parts = new Array(FIRST_BATCH);
  for (let i = 0; i < FIRST_BATCH; i++) {
    parts[i] = record(`${RUN_ID}-fs-${first + i}`, first + i, date, time, 0);
  }
  post(parts);
}
