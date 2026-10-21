<script setup lang="ts">
import { ref } from "vue";
import {
  Alert,
  Avatar,
  Button,
  Col,
  Drawer,
  Form,
  FormItem,
  Input,
  InputNumber,
  Modal,
  Row,
  Space,
  Tooltip,
} from "ant-design-vue";
import { CircleHelp, Upload } from "lucide-vue-next";
import { requestClient } from "#/api/request";
import type { useSocialPlatformCatalogRuntime } from "../model/useSocialPlatformCatalogRuntime";
import { resolveSocialPlatformLogoUrl } from "../lib/social-platform-logo";
const props = defineProps<{ runtime: ReturnType<typeof useSocialPlatformCatalogRuntime> }>();
const runtime = props.runtime;
const {
  platformEditorOpen,
  platformEditorMode,
  platformEditorLoading,
  platformEditorError,
  platformForm,
  platformFormDirty,
  platformEditorLatest,
  platformEditorReviewRequired,
} = runtime;
const platformLogoInput = ref<HTMLInputElement>();
const logoUrl = (value: null | string | undefined) =>
  resolveSocialPlatformLogoUrl(value, import.meta.env.BASE_URL, platformForm.platformKey);
function closePlatformEditor() {
  if (platformEditorLoading.value) return;
  if (!platformFormDirty.value) {
    platformEditorOpen.value = false;
    return;
  }
  Modal.confirm({
    title: "普通资料尚未保存",
    content: "继续编辑可以保存本次资料；放弃只清除此表单的输入。",
    okText: "放弃资料修改",
    cancelText: "继续编辑",
    onOk: () => {
      platformEditorOpen.value = false;
    },
  });
}

async function uploadPlatformLogo(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = "";
  if (!file || platformEditorLoading.value) return;
  if (!["image/png", "image/jpeg", "image/webp", "image/gif"].includes(file.type) || file.size > 2 * 1024 * 1024) {
    platformEditorError.value = "Logo 仅支持 PNG/JPEG/WebP/GIF，且不超过 2 MiB。";
    return;
  }
  platformEditorLoading.value = true;
  platformEditorError.value = "";
  try {
    const formData = new FormData();
    formData.append("file", file);
    const asset = await requestClient.post<{ publicUrl?: string | null }>("/material/asset/upload", formData);
    if (!asset.publicUrl) throw new Error("Logo 上传成功但没有可用访问地址。");
    platformForm.logoUrl = asset.publicUrl;
  } catch (error) {
    platformEditorError.value = error instanceof Error ? error.message : "Logo 上传失败，请重试。";
  } finally {
    platformEditorLoading.value = false;
  }
}
</script>
<template>
  <Drawer
    destroy-on-close
    :open="platformEditorOpen"
    :title="platformEditorMode === 'create' ? '新增平台' : '编辑平台资料'"
    width="min(680px, 100vw)"
    :mask-closable="!platformEditorLoading"
    @close="closePlatformEditor"
  >
    <template #extra>
      <Space>
        <Button :disabled="platformEditorLoading" @click="closePlatformEditor">取消</Button>
        <Button
          type="primary"
          :loading="platformEditorLoading"
          :disabled="platformEditorReviewRequired"
          @click="runtime.submitPlatformEditor"
        >
          保存
        </Button>
      </Space>
    </template>
    <Space direction="vertical" :size="20" class="w-full">
      <Alert v-if="platformEditorError" class="mb-3" type="error" show-icon :message="platformEditorError" />
      <Button
        v-if="platformEditorError && platformEditorMode === 'edit'"
        class="mb-3"
        :disabled="platformEditorLoading"
        @click="runtime.reloadPlatformEditor()"
      >
        读取最新资料，保留草稿
      </Button>
      <Alert
        v-if="platformEditorReviewRequired"
        class="mb-3"
        type="warning"
        show-icon
        message="最新平台资料已读取，本次输入已保留。核对下列当前值和表单修改后才能采用新版本。"
      />
      <div
        v-if="platformEditorLatest && platformEditorReviewRequired"
        class="mb-3 grid gap-2 rounded-md border border-border p-3 text-sm"
      >
        <p>当前名称：{{ platformEditorLatest.name }}</p>
        <p>当前官网：{{ platformEditorLatest.officialSite || "未填写" }}</p>
        <p>当前开发文档：{{ platformEditorLatest.documentationUrl || "未填写" }}</p>
        <p>当前服务区域：{{ platformEditorLatest.serviceRegion || "未填写" }}</p>
        <p>当前 Logo：{{ platformEditorLatest.logoUrl || "未填写" }}</p>
        <p>当前排序：{{ platformEditorLatest.sortOrder ?? "未读取" }}</p>
        <p class="whitespace-pre-wrap">当前说明：{{ platformEditorLatest.description || "未填写" }}</p>
        <Button class="w-fit" @click="runtime.confirmPlatformEditorLatest()">已核对，采用当前版本</Button>
      </div>
      <Form
        :model="platformForm"
        layout="vertical"
        :disabled="platformEditorLoading"
        @finish="runtime.submitPlatformEditor"
      >
        <Row :gutter="16">
          <Col :span="24">
            <div class="mb-4 text-base font-semibold">平台资料</div>
          </Col>
          <Col :span="24">
            <FormItem label="Logo">
              <button
                aria-label="更换平台 Logo"
                class="group cursor-pointer rounded-md border-0 bg-transparent p-0 disabled:cursor-not-allowed disabled:opacity-60"
                type="button"
                :disabled="platformEditorLoading"
                @click="platformLogoInput?.click()"
              >
                <span class="relative block size-16 overflow-hidden rounded-md">
                  <Avatar shape="square" :size="64" :src="logoUrl(platformForm.logoUrl) || undefined">
                    {{ platformForm.name.slice(0, 1) || "P" }}
                  </Avatar>
                  <span
                    class="pointer-events-none absolute inset-0 grid place-items-center bg-black/45 text-white opacity-0 transition-opacity group-hover:opacity-100"
                  >
                    <Upload class="size-5" />
                  </span>
                </span>
              </button>
              <input
                ref="platformLogoInput"
                type="file"
                accept="image/png,image/jpeg,image/webp,image/gif"
                aria-hidden="true"
                style="display: none"
                :disabled="platformEditorLoading"
                @change="uploadPlatformLogo"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem label="平台名称" required><Input v-model:value="platformForm.name" /></FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem required>
              <template #label>
                平台标识
                <Tooltip title="系统唯一标识，创建后不可修改">
                  <CircleHelp class="ml-1 inline-block size-3.5 text-muted-foreground" />
                </Tooltip>
              </template>
              <Input
                v-model:value="platformForm.platformKey"
                :disabled="platformEditorMode === 'edit'"
                placeholder="例如 douyin"
                :maxlength="64"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem label="官网">
              <Input
                :value="platformForm.officialSite ?? ''"
                placeholder="https://..."
                @update:value="platformForm.officialSite = $event || null"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem label="官方开发文档">
              <Input
                :value="platformForm.documentationUrl ?? ''"
                placeholder="https://..."
                @update:value="platformForm.documentationUrl = $event || null"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem label="服务区域">
              <Input
                :value="platformForm.serviceRegion ?? ''"
                @update:value="platformForm.serviceRegion = $event || null"
              />
            </FormItem>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem label="Logo 引用">
              <Input
                :value="platformForm.logoUrl ?? ''"
                placeholder="HTTPS 或受控对象存储引用"
                @update:value="platformForm.logoUrl = $event || null"
              />
            </FormItem>
          </Col>
          <Col :span="24">
            <FormItem>
              <template #label>平台说明
                <Tooltip title="简述平台定位、适合发布的内容，以及用户通过哪种方式连接账号。具体操作步骤在对接配置中维护。"><CircleHelp class="ml-1 inline-block size-3.5 text-muted-foreground" /></Tooltip>
              </template>
              <Input.TextArea
                :value="platformForm.description ?? ''"
                :rows="3"
                :maxlength="2000"
                placeholder="例如：微信公众号面向订阅用户发布图文与图片；账号管理员在开发设置获取 AppID、AppSecret 后填写连接。"
                @update:value="platformForm.description = $event || null"
              />
            </FormItem>
          </Col>
          <Col :span="24">
            <div class="mb-4 mt-2 text-base font-semibold">目录排序</div>
          </Col>
          <Col :xs="24" :sm="12">
            <FormItem label="目录排序（0–1000000）">
              <InputNumber
                :value="platformForm.sortOrder ?? undefined"
                @change="platformForm.sortOrder = typeof $event === 'number' ? $event : undefined"
                class="w-full"
                :min="0"
                :max="1000000"
                :precision="0"
              />
            </FormItem>
          </Col>
          <Col :span="24">
            <p class="text-xs text-muted-foreground">用户账号所需参数在平台详情的对接配置中定义。</p>
          </Col>
        </Row>
      </Form>
    </Space>
  </Drawer>
</template>
