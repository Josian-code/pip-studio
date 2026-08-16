<script setup lang="ts">
import type { VbenFormSchema } from '#/adapter/form';
import type { PipSessionUser } from '#/api';

import { computed, onMounted, ref } from 'vue';

import { ProfileBaseSetting } from '@vben/common-ui';

import { message } from 'ant-design-vue';

import { getUserSessionApi, updateUserAccountProfileApi } from '#/api';
import { useAuthStore } from '#/store';

const profileBaseSettingRef = ref<null | {
  getFormApi: () => {
    setValues: (values: Record<string, unknown>) => void;
  };
}>(null);
const authStore = useAuthStore();

const formSchema = computed((): VbenFormSchema[] => {
  return [
    {
      fieldName: 'nickname',
      component: 'Input',
      label: '昵称',
    },
    {
      fieldName: 'username',
      component: 'Input',
      componentProps: {
        disabled: true,
      },
      label: '用户名',
    },
    {
      fieldName: 'role',
      component: 'Input',
      componentProps: {
        disabled: true,
      },
      label: '角色',
    },
    {
      fieldName: 'avatarUrl',
      component: 'Input',
      label: '头像地址',
    },
    {
      fieldName: 'phone',
      component: 'Input',
      label: '手机号',
    },
    {
      fieldName: 'email',
      component: 'Input',
      label: '邮箱',
    },
    {
      fieldName: 'intro',
      component: 'Textarea',
      label: '个人简介',
    },
  ];
});

function profileValues(user: PipSessionUser) {
  return {
    avatarUrl: user.avatarUrl || '',
    email: user.email || '',
    intro: user.intro || '',
    nickname: user.nickname || user.name || user.username || '',
    phone: user.phone || '',
    role: user.role || '',
    username: user.username || user.name || '',
  } satisfies Record<string, unknown>;
}

async function loadProfile() {
  try {
    const session = await getUserSessionApi();
    if (!session.authenticated || !session.user) {
      throw new Error('登录状态已失效');
    }
    profileBaseSettingRef.value
      ?.getFormApi()
      .setValues(profileValues(session.user));
  } catch (error) {
    message.error(error instanceof Error ? error.message : '个人资料加载失败');
  }
}

async function handleSubmit(values: Record<string, unknown>) {
  try {
    const result = await updateUserAccountProfileApi({
      avatarUrl: String(values.avatarUrl || ''),
      email: String(values.email || ''),
      intro: String(values.intro || ''),
      nickname: String(values.nickname || ''),
      phone: String(values.phone || ''),
    });
    await authStore.fetchUserInfo();
    message.success(result.message || '基本资料已更新');
  } catch {
    // 请求拦截器已展示后端错误，保留表单内容供修正后重试。
  }
}

onMounted(loadProfile);
</script>
<template>
  <ProfileBaseSetting
    ref="profileBaseSettingRef"
    :form-schema="formSchema"
    @submit="handleSubmit"
  />
</template>
