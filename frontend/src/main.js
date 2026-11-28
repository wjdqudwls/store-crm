import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import ko from 'element-plus/es/locale/lang/ko'
import dayjs from 'dayjs'
import 'dayjs/locale/ko'

// 날짜 고르기의 요일·달 이름도 한국어로
dayjs.locale('ko')

// 글꼴 파일은 앱에 넣는다. 화면에서 쓰는 4가지 굵기만 (05 1.7)
import '@fontsource/ibm-plex-sans-kr/400.css'
import '@fontsource/ibm-plex-sans-kr/500.css'
import '@fontsource/ibm-plex-sans-kr/600.css'
import '@fontsource/ibm-plex-sans-kr/700.css'

// 우리 색·글꼴 이름(05 1.6·1.7). Element Plus 스타일 뒤에 둬야 덮어쓴다 (ADR-034)
import './styles/tokens.css'
import './styles/element-theme.css'
import './styles/base.css'
import './styles/page.css'

import App from './App.vue'
import router from './router'
import { setAuthLostHandler } from './api/http'
import { useSessionStore } from './stores/session'
import { isFake } from './api/mode'
import { registerServiceWorker } from './pwa/register'

const app = createApp(App)

app.use(createPinia())
app.use(router)
app.use(ElementPlus, { locale: ko })

// 로그인이 끊기면(갱신 실패·비활성 계정) 계정 정보를 지우고 로그인 화면으로 보낸다 (F13)
setAuthLostHandler(() => {
  useSessionStore().logout()
  router.push('/login')
})

app.mount('#app')
registerServiceWorker(router, { fake: isFake, base: import.meta.env.BASE_URL })
