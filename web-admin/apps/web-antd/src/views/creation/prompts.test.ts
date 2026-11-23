import { createApp, h, nextTick } from 'vue';
import { expect, it, vi } from 'vitest';
import Prompts from './prompts.vue';
vi.mock('@vben/common-ui', () => ({
  Page: { template: '<main><slot/></main>' },
}));
const { get, post } = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }));
vi.mock('#/api/request', () => ({ requestClient: { get, post } }));
const flush = () => new Promise((resolve) => setTimeout(resolve, 0));
it('opens the selected card with complete text and restores only that prompt after saving', async () => {
  get.mockResolvedValue([
    {
      key: 'ARTICLE',
      label: '图文正文',
      text: '完整正文\n第二段',
      original: '正文默认',
    },
    {
      key: 'IMAGE',
      label: '图片创作',
      text: '定制图片\n后续指令',
      original: '默认图片',
    },
  ]);
  const app = createApp({ render: () => h(Prompts) });
  app.mount(document.body.appendChild(document.createElement('div')));
  try {
    await flush();
    await nextTick();
    expect(
      [...document.querySelectorAll('h2')].map((el) => el.textContent),
    ).toEqual(['文章创作', '图片创作']);
    expect(document.querySelector('textarea')).toBeNull();
    const button = (text: string) =>
      [...document.querySelectorAll('button')].find((el) =>
        el.textContent?.replace(/\s/g, '').includes(text),
      )!;
    button('图片创作').click();
    await flush();
    expect(document.querySelector('textarea')?.value).toBe(
      '定制图片\n后续指令',
    );
    button('恢复默认提示词').click();
    await nextTick();
    expect(post).not.toHaveBeenCalled();
    button('保存').click();
    await flush();
    expect(post).toHaveBeenCalledWith('/ai/admin/prompts', {
      key: 'IMAGE',
      text: '',
    });
    button('图文正文').click();
    await flush();
    expect(document.querySelector('textarea')?.value).toBe('完整正文\n第二段');
  } finally {
    app.unmount();
    document.body.innerHTML = '';
  }
});
