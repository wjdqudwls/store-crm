/**
 * 서비스 워커 등록 (CAL-08, ADR-035). 실서버 화면에서만 켠다.
 * 알림을 눌렀을 때 서비스 워커가 보내는 { type: 'OPEN', path }를 받아 화면을 옮긴다.
 * 푸시 구독(공개키·권한)은 알림 설정 화면에서 따로 한다.
 */
export function registerServiceWorker(router, { fake, base }) {
  if (fake || !navigator.serviceWorker) return
  navigator.serviceWorker.addEventListener('message', (e) => {
    if (e.data?.type === 'OPEN') router.push(e.data.path)
  })
  // 등록에 실패해도 앱은 그대로 쓴다 (알림함은 남는다)
  navigator.serviceWorker.register(`${base}sw.js`).catch(() => {})
}
