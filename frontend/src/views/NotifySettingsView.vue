<script setup>
import { onMounted, ref } from 'vue'
import LoadError from '@/components/LoadError.vue'
import { useLoadError } from '@/composables/useLoadError'
import { ElMessage } from 'element-plus'
import { getNotifySetting, saveNotifySetting } from '@/api/notifications'
import { timingLabels } from '@/features/customer/reminder'
import { isFake } from '@/api/mode'
import { apiMessage } from '@/utils/apiMessage'
import { currentSubscription, pushSupported, subscribePush, unsubscribePush } from '@/pwa/push'

/**
 * 내 알림 설정 `/me/notifications` (01 CAL-12·13, 직원만).
 * 방문 예약·재연락 알림을 언제 받을지, 이 폰에서 푸시 알림을 받을지 고른다.
 * 실서버의 푸시 스위치는 '이 폰' 상태다: 계정에 구독이 있고(`push`) 이 브라우저도 구독한 경우에만 켜짐.
 * 데모는 브라우저 알림 권한과 시험 알림만 한다.
 */
const timing = ref('DAY_BEFORE')
const push = ref(false)
const pushBusy = ref(false)
const loaded = ref(false)
const permission = ref(
  typeof Notification === 'undefined' ? 'unsupported' : Notification.permission,
)

const { error, retrying, run } = useLoadError()
const load = () =>
  run(async () => {
    const s = await getNotifySetting()
    timing.value = s.timing
    push.value = isFake ? s.push : s.push && !!(await currentSubscription().catch(() => null))
    loaded.value = true
  })
onMounted(load)

async function save() {
  try {
    await saveNotifySetting({ timing: timing.value, push: push.value })
    ElMessage.success('알림 설정을 저장했습니다')
  } catch (e) {
    ElMessage.error(apiMessage(e, '저장됐는지 확인하지 못했습니다. 다시 눌러 주세요'))
    load() // 화면 값을 서버 값으로 되돌린다
  }
}

const unsupportedText =
  '이 브라우저는 알림을 지원하지 않습니다. 아이폰은 홈 화면에 추가한 뒤 켤 수 있어요'

/** 권한을 아직 안 받았으면 묻는다. 아이폰은 누른 직후에 물어야 해서 다른 요청보다 먼저 부른다 */
async function askPermission() {
  if (permission.value === 'unsupported' || (!isFake && !pushSupported())) {
    ElMessage.warning(unsupportedText)
    return false
  }
  if (permission.value !== 'granted') permission.value = await Notification.requestPermission()
  if (permission.value === 'granted') return true
  ElMessage.warning('알림 권한을 허용해야 받을 수 있어요')
  return false
}

async function togglePush(on) {
  pushBusy.value = true
  try {
    if (on && !(await askPermission())) {
      push.value = false
    } else if (isFake) {
      await save()
    } else if (on) {
      if ((await subscribePush()) === 'no-key') {
        push.value = false
        ElMessage.info('서버에서 폰 푸시를 아직 켜지 않았어요. 알림은 알림함에서 확인할 수 있어요')
      } else {
        ElMessage.success('이 폰에서 알림을 받아요')
      }
    } else {
      await unsubscribePush()
      ElMessage.success('이 폰의 푸시 알림을 껐어요')
    }
  } catch (e) {
    push.value = !on
    ElMessage.error(apiMessage(e, '폰 알림 설정을 바꾸지 못했습니다. 다시 눌러 주세요'))
  } finally {
    pushBusy.value = false
  }
}

async function testPush() {
  const title = 'CRM pos'
  const options = { body: '내일 김하늘님 방문 예정이에요.' }
  if (isFake) return new Notification(title, options)
  // 안드로이드 Chrome은 서비스 워커로만 알림을 띄울 수 있다
  const registration = await navigator.serviceWorker.ready
  registration.showNotification(title, { ...options, icon: 'icons/icon-192.png' })
}

const timingOptions = Object.entries(timingLabels)
</script>

<template>
  <div class="page page--narrow">
    <header class="page__head">
      <h1 class="page__title">알림 설정</h1>
    </header>

    <LoadError :error="error" :busy="retrying" @retry="load" />

    <div v-if="loaded" class="card">
      <div class="ftable ftable--2">
        <div class="ft-caption">방문 예약 · 다시 연락 알림</div>
        <div class="ft-label">알림 시점</div>
        <div class="ft-value">
          <el-radio-group v-model="timing" @change="save">
            <el-radio-button v-for="[v, l] in timingOptions" :key="v" :value="v">{{
              l
            }}</el-radio-button>
          </el-radio-group>
          <p class="muted">
            아침 9시에 보냅니다. 같은 날 고객이 여럿이면 "내일 고객님들이 방문할 예정이에요."처럼
            하나로 묶습니다.
          </p>
        </div>
        <div class="ft-label">폰 푸시 알림</div>
        <div class="ft-value">
          <div class="ft-inline">
            <el-switch
              v-model="push"
              active-text="이 폰에서 받기"
              :loading="pushBusy"
              @change="togglePush"
            />
            <el-button v-if="push && permission === 'granted'" size="small" @click="testPush">
              시험 알림 보내기
            </el-button>
          </div>
          <p class="muted">
            앱을 열지 않아도 폰에 알림이 울립니다. 로그아웃하면 이 폰의 푸시는 꺼집니다. 아이폰은
            Safari에서 [공유] → [홈 화면에 추가]를 한 뒤 켤 수 있어요.
          </p>
        </div>
      </div>
      <p v-if="isFake" class="draft-note pw__note">
        데모: 서버가 없어 실제 푸시는 오지 않고, 브라우저 권한과 시험 알림만 확인합니다.
      </p>
    </div>
  </div>
</template>

<style scoped>
.pw__note {
  margin-top: 12px;
}
</style>
