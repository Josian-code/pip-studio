export type ModelType = 'llm' | 'image' | 'video' | 'audio';
export interface Provider {
  type: ModelType;
  key: string;
  bindingKey?: string;
  label: string;
  protocol: string;
  apiFormat: string;
  model: string;
  baseUrl: string;
  icon: string;
  websiteUrl: string;
  modelsUrl?: string;
  custom?: boolean;
  fields: string[];
}
export const labels: Record<string, string> = {
  name: '配置名称',
  websiteUrl: '官网链接',
  apiFormat: 'API 格式',
  baseUrl: '请求地址',
  apiKey: 'API Key',
  model: '模型名称',
  apiSecret: 'API Secret',
};
export const types = [
  { value: 'llm', label: '文本' },
  { value: 'image', label: '图片' },
  { value: 'video', label: '视频' },
  { value: 'audio', label: '音频' },
] satisfies { value: ModelType; label: string }[];
