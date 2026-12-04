// 부하 테스트 스크립트가 함께 쓰는 레코드 생성기.
// 과제 샘플(§2)과 같은 필드 구성의 표준 포맷 레코드를 JSON 문자열로 바로 만든다.
// k6의 JS 엔진에서 큰 객체를 JSON.stringify하면 부하 생성기가 먼저 느려지기 때문이다.

const CARD_SOURCES = ['SHINHAN', 'KB', 'HYUNDAI', 'BC'];
const DELIVERY_SOURCES = ['BAEMIN', 'COUPANG_EATS', 'YOGIYO'];

function pick(list) {
  return list[Math.floor(Math.random() * list.length)];
}

// 채널 비율은 카드 50%, 배달앱 40%, 온라인쇼핑 10%다. cancelRatio 비율만큼 CANCELED로 만든다.
export function record(txnId, businessId, date, time, cancelRatio) {
  const status = Math.random() < cancelRatio ? 'CANCELED' : 'APPROVED';
  const amount = 5000 + Math.floor(Math.random() * 90) * 500;
  const common = `"business_id":${businessId},"source_txn_id":"${txnId}","status":"${status}","amount":${amount},`
    + `"transacted_at":"${date}T${time}+09:00","business_date":"${date}"`;
  const r = Math.random();
  if (r < 0.5) {
    const fee = Math.floor(amount * 0.015);
    return `{"revenue_type":"CARD","source":"${pick(CARD_SOURCES)}",${common},"card_status":"${status}",`
      + `"authorization_number":"${txnId.slice(-8)}","card_number":"0000000016054829","merchant_number":"0012345678",`
      + `"fee":${fee},"payment":${amount - fee}}`;
  }
  if (r < 0.9) {
    return `{"revenue_type":"DELIVERY_APP","source":"${pick(DELIVERY_SOURCES)}",${common},"order_number":"${txnId}",`
      + `"order_amount":${amount - 3000},"delivery_tip":3000,"small_order_fee":0,"payment_method":"BARO",`
      + `"service_type":"BAEMIN","shop_name":"부하테스트식당"}`;
  }
  return `{"revenue_type":"ONLINE_SHOPPING","source":"NAVER_SMARTSTORE",${common},"order_id":"${txnId}",`
    + `"product_id":"${txnId}","product_type":"PROD_ORDER","product_name":"수제 치킨 소스 500g","pay_date":"${date}",`
    + `"settle_type":"NORMAL_SETTLE_ORIGINAL","pay_amount":${amount},"pay_commission_amount":476,`
    + `"shopping_commission_amount":258,"other_commission_amount":0,"settle_expect_amount":${amount - 734},`
    + `"settle_expect_date":"${date}"}`;
}

// KST 기준 오늘 날짜(yyyy-MM-dd)와 지금 시각(HH:mm:ss).
export function kstNow() {
  const now = new Date(Date.now() + 9 * 3600 * 1000).toISOString();
  return { date: now.slice(0, 10), time: now.slice(11, 19) };
}
