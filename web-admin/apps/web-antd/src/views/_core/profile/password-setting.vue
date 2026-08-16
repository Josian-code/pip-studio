<script setup lang="ts">
import type { VbenFormSchema } from '#/adapter/form';

import { computed, ref } from 'vue';

import { ProfilePasswordSetting, z } from '@vben/common-ui';

import { message } from 'ant-design-vue';

import { updateUserPasswordApi } from '#/api';

const profilePasswordSettingRef = ref<null | {
  getFormApi: () => {
    resetForm: () => void;
  };
}>(null);

const formSchema = computed((): VbenFormSchema[] => {
  return [
    {
      fieldName: 'newPassword',
      label: '新密码',
      component: 'VbenInputPassword',
      componentProps: {
        passwordStrength: true,
        placeholder: '请输入新密码',
      },
      rules: z.string().min(1, { message: '请输入新密码' }),
    },
    {
      fieldName: 'confirmPassword',
      label: '确认密码',
      component: 'VbenInputPassword',
      componentProps: {
        passwordStrength: true,
        placeholder: '请再次输入新密码',
      },
      dependencies: {
        rules(values) {
          const { newPassword } = values;
          return z
            .string({ required_error: '请再次输入新密码' })
            .min(1, { message: '请再次输入新密码' })
            .refine((value) => value === newPassword, {
              message: '两次输入的密码不一致',
            });
        },
        triggerFields: ['newPassword'],
      },
    },
  ];
});

async function handleSubmit(values: Record<string, unknown>) {
  const password = String(values.newPassword || '');
  if (!password) return;
  try {
    await updateUserPasswordApi(password);
    profilePasswordSettingRef.value?.getFormApi().resetForm();
    message.success('密码修改成功');
  } catch {
    // 请求拦截器已展示后端错误，保留表单内容供修正后重试。
  }
}
</script>
<template>
  <ProfilePasswordSetting
    ref="profilePasswordSettingRef"
    class="w-1/3"
    :form-schema="formSchema"
    @submit="handleSubmit"
  />
</template>
