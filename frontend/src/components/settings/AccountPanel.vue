<script setup>
import { computed, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useSessionStore } from '@/stores/session'
import { isFake } from '@/api/mode'
import { changePassword } from '@/api/auth'
import { setTokens } from '@/api/tokens'
import { passwordErrors } from '@/features/auth/passwordError'
import { dropPushOnLogout } from '@/pwa/push'
import { accountLabel } from '@/config/menus'

/**
 * 내 계정 (설정 화면의 '내 계정' 탭, 05 SCR-10, AUTH-04). 개인 계정(직원·본사)만.
 * 이름·직급·매장을 보여 주고, 비밀번호 바꾸기와 모든 기기 로그아웃을 한다. 옛 주소 `/me/password`는 이 탭으로 보낸다.
 * 실서버는 `PATCH /me/password`(성공하면 새 토큰이 와서 저장한다, 다른 기기는 로그아웃), 데모는 규칙만 확인한다.
 */
const router = useRouter()
const session = useSessionStore()
const saving = ref(false)
const form = reactive({ current: '', next: '', confirm: '' })
const errors = ref({})
const storeText = computed(() => session.me.storeName ?? '전 매장')

async function save() {
  const e = {}
  if (!form.current) e.current = '현재 비밀번호를 입력해 주세요'
  if (!/^(?=.*[A-Za-z])(?=.*\d).{8,}$/.test(form.next))
    e.next = '8자 이상, 영문과 숫자를 섞어 주세요'
  if (form.next !== form.confirm) e.confirm = '새 비밀번호가 서로 다릅니다'
  errors.value = e
  if (Object.keys(e).length) return
  if (!isFake) {
    saving.value = true
    try {
      setTokens(await changePassword(form.current, form.next))
    } catch (err) {
      errors.value = passwordErrors(err)
      return
    } finally {
      saving.value = false
    }
  }
  ElMessage.success('비밀번호를 바꿨습니다. 다른 기기의 로그인이 끊겼습니다')
  Object.assign(form, { current: '', next: '', confirm: '' })
}

async function logoutAll() {
  try {
    await ElMessageBox.confirm('모든 기기에서 로그아웃할까요?', '모든 기기에서 로그아웃', {
      confirmButtonText: '로그아웃',
      cancelButtonText: '돌아가기',
    })
  } catch {
    return
  }
  try {
    await dropPushOnLogout()
    await session.logoutAll()
  } catch (err) {
    ElMessage.error(err?.body?.message ?? '로그아웃하지 못했습니다. 다시 눌러 주세요')
    return
  }
  router.push('/login')
}
</script>

<template>
  <div class="account">
    <dl class="account__info">
      <dt>이름 · 직급</dt>
      <dd>{{ accountLabel(session.me) }}</dd>
      <dt>매장</dt>
      <dd>{{ storeText }}</dd>
    </dl>
    <h2 class="account__title">비밀번호 바꾸기</h2>
    <form class="pw" @submit.prevent="save">
      <el-form label-position="top">
        <el-form-item label="현재 비밀번호" :error="errors.current">
          <el-input
            v-model="form.current"
            type="password"
            show-password
            autocomplete="current-password"
          />
        </el-form-item>
        <el-form-item label="새 비밀번호 (8자 이상, 영문과 숫자)" :error="errors.next">
          <el-input v-model="form.next" type="password" show-password autocomplete="new-password" />
        </el-form-item>
        <el-form-item label="새 비밀번호 확인" :error="errors.confirm">
          <el-input
            v-model="form.confirm"
            type="password"
            show-password
            autocomplete="new-password"
          />
        </el-form-item>
      </el-form>
      <div class="pw__actions">
        <el-button text type="danger" @click="logoutAll">모든 기기에서 로그아웃</el-button>
        <el-button type="primary" native-type="submit" :loading="saving">바꾸기</el-button>
      </div>
    </form>
  </div>
</template>

<style scoped>
.account {
  max-width: 480px;
}
.account__info {
  display: grid;
  grid-template-columns: 96px 1fr;
  gap: 6px 12px;
  margin: 0 0 20px;
}
.account__info dt {
  color: var(--color-text-muted);
  font-size: var(--font-size-sm);
}
.account__info dd {
  margin: 0;
}
.account__title {
  margin: 0 0 12px;
  font-size: var(--font-size-lg);
}
.pw__actions {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
</style>
