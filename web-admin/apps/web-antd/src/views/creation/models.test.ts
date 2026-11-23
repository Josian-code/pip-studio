import {createApp, h, nextTick} from 'vue';
import {expect,it,vi} from 'vitest';
import Models from './models.vue';

vi.mock('@vben/common-ui',()=>({Page:{template:'<main><slot/></main>'}}));
const {get,post}=vi.hoisted(()=>({get:vi.fn(),post:vi.fn()}));
vi.mock('#/api/request',()=>({requestClient:{get,post}}));
const flush=()=>new Promise(resolve=>setTimeout(resolve,0));

it('uses the selected type and catalog fields when saving a system default',async()=>{
  const empty={status:'empty',revision:'',providerKey:'',model:''};
  get.mockImplementation(async path=>path.endsWith('/providers')?[
    {type:'llm',key:'text',label:'文本专用厂商',fields:['apiKey']},
    {type:'video',key:'film',label:'视频专用厂商',protocol:'custom',apiFormat:'openai',baseUrl:'https://example.org/v1',model:'film-v1',icon:'video.svg',websiteUrl:'',fields:['apiKey']},
  ]:path.endsWith('/detector')?{configured:false}:empty);
  post.mockResolvedValue({...empty,status:'stored',model:'film-v1',providerKey:'film'});
  const app=createApp({render:()=>h(Models)});app.mount(document.body.appendChild(document.createElement('div')));
  try {
    await flush();await nextTick();
    const row=Array.from(document.querySelectorAll('.setting-row')).find(el=>el.textContent?.includes('视频模型'))!;
    row.querySelector('button')!.click();await flush();await nextTick();
    const dialog=document.querySelector('.model-dialog')!;
    expect(dialog.textContent).toContain('视频专用厂商'); expect(dialog.textContent).not.toContain('文本专用厂商');
    expect(dialog.textContent).not.toContain('请求地址');expect(dialog.textContent).not.toContain('模型名称');
    const key=dialog.querySelector<HTMLInputElement>('input[type=password]')!;key.value='fake-test-key';key.dispatchEvent(new Event('input',{bubbles:true}));await nextTick();
    document.querySelector<HTMLButtonElement>('.ant-modal-footer .ant-btn-primary')!.click();await flush();
    expect(post).toHaveBeenCalledWith('/ai/admin/modelDefault/video',expect.objectContaining({providerKey:'film',model:'film-v1',apiKey:'fake-test-key',baseUrl:'https://example.org/v1'}));
    expect(row.textContent).toContain('film-v1');
  }finally {app.unmount();document.body.innerHTML='';}
});
