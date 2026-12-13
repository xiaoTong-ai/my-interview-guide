import { test, expect, type Page } from '@playwright/test';
import { mockAuthenticatedUser } from './helpers/auth';
import type { ResumeRevision } from '../src/types/resumeWorkbench';
const originalText = '张三 男\n手机 13800000000\n邮箱 test@example.com\n求职意向：Java 后端\nQQ 12345\n教育背景\n示例大学 2022.09 至 2026.06\n计算机科学 | 本科\n专业技能\n熟悉 Java\n熟悉 Redis\n项目经历\n抽奖系统 2025.01 至 2026.01\n技术栈 Spring Boot\n负责库存模块';
const fixture = (): ResumeRevision => ({
  resumeId:42,id:1,revision:1,contentHash:'hash',template:'blue',accepted:[],createdAt:'2026-12-13T10:00:00',status:'COMPLETED',error:null,
  content:{name:'',role:'',contact:'',summary:'',skills:'',experience:'',education:'',other:'',documentText:originalText,layout:null},
  analysis:{overallScore:62,summary:'建议突出个人贡献',strengths:[],suggestions:[{category:'项目',priority:'高',issue:'明确个人贡献',recommendation:'说明本人负责的接口与业务链路。'}]},
  suggestions:[],rewriteTask:{status:'IDLE',suggestionIndex:null,error:null,startedAt:null},
});
async function setup(page: Page, mode: 'success'|'fail-once'|'conflict'|'empty'|'enqueue-failure'='success') {
  await mockAuthenticatedUser(page);
  let rows: ResumeRevision[]= mode === 'empty' ? [] : [fixture()]; let jobs=0;let polls=0;
  await page.route('**/api/resumes/42/detail',r=>r.fulfill({json:{code:200,message:'success',data:{id:42,filename:'原稿.pdf',resumeText:originalText,analyses:[],interviews:[]}}}));
  await page.route('**/api/resumes/42/workbench**',async route=>{
    const url=new URL(route.request().url());const method=route.request().method();
    const success=(data:unknown)=>route.fulfill({json:{code:200,message:'success',data}});
    if(url.pathname.endsWith('/original'))return route.fulfill({body:Buffer.from('%PDF-1.4\n%%EOF'),contentType:'application/pdf'});
    if(url.pathname.endsWith('/export'))return route.fulfill({body:Buffer.from('saved document'),contentType:'application/pdf'});
    if(url.pathname.endsWith('/rewrite')){
      expect(url.searchParams.get('suggestionIndex')).toBe('0');jobs++;polls=0;
      if(mode==='enqueue-failure')return route.fulfill({json:{code:2007,message:'改写任务入队失败，请稍后重试',data:null}});
      rows[0]={...rows[0],rewriteTask:{status:'PENDING',suggestionIndex:0,error:null,startedAt:new Date().toISOString()}};
      return success(rows[0]);
    }
    if(/\/versions\/\d+$/.test(url.pathname)){
      const version=Number(url.pathname.split('/').at(-1));const row=rows.find(r=>r.revision===version)!;
      if(['PENDING','PROCESSING'].includes(row.rewriteTask?.status??'')){
        polls++;
        if(mode==='fail-once'&&jobs===1)row.rewriteTask={...row.rewriteTask!,status:'FAILED',error:'生成超时，请重试或自行编辑'};
        else if(polls>=2){row.rewriteTask={...row.rewriteTask!,status:'COMPLETED'};row.suggestions=[{id:'patch-1',suggestionIndex:0,field:'documentText',issue:'明确个人贡献',before:'负责库存模块',after:'负责库存模块的接口设计与开发',missingInformation:'说明本人负责的接口与业务链路。'}];}
        else row.rewriteTask={...row.rewriteTask!,status:'PROCESSING'};
      }
      return success(row);
    }
    if(url.pathname.endsWith('/versions'))return success(rows);
    if(method==='POST'){rows=[fixture()];return success(rows[0]);}
    if(method==='PUT'){
      if(mode==='conflict')return route.fulfill({json:{code:400,message:'草稿已在其他窗口更新，请先复制当前修改，再重新加载最新版本',data:null}});
      const body=route.request().postDataJSON();expect(body.baseRevision).toBe(rows[0].revision);
      rows.unshift({...rows[0],...body,id:rows[0].id+1,revision:rows[0].revision+1,status:'IDLE',analysis:null,suggestions:[],rewriteTask:{status:'IDLE',suggestionIndex:null,error:null,startedAt:null}});
      return success(rows[0]);
    }
    return success(rows[0]);
  });
  await page.goto('/history/42/edit');
  return { rows:()=>rows,jobs:()=>jobs };
}
async function generate(page: Page){
  await page.getByRole('button',{name:'AI 优化建议',exact:true}).click();
  await page.getByRole('button',{name:'生成当前建议的改写',exact:true}).click();
}

test('单条异步改写完成后可以采纳，预览、模块表单及保存版本同步更新',async({page})=>{
  const server=await setup(page);
  await generate(page);
  await expect(page.locator('.rw-progress')).toContainText('正在生成第 1 条');
  await expect(page.getByRole('button',{name:'采纳此建议',exact:true})).toBeEnabled({timeout:15000});
  await page.getByRole('button',{name:'采纳此建议',exact:true}).click();
  await expect(page.locator('.rw-paper')).toContainText('负责库存模块的接口设计与开发');
  await expect(page.getByRole('button',{name:'已采纳',exact:true})).toBeDisabled();
  await expect.poll(()=>server.rows()[0].revision).toBe(2);
  expect(server.rows()[0].content.layout?.sections.find(s=>s.kind==='projects')?.entries[0].details).toContain('接口设计与开发');
  await page.getByRole('button',{name:'编辑内容',exact:true}).click();
  await page.getByRole('navigation',{name:'简历内容模块'}).getByRole('button',{name:'项目经历',exact:true}).click();
  await expect(page.getByLabel('职责、项目描述与成果',{exact:true})).toHaveValue('负责库存模块的接口设计与开发');
  await page.screenshot({path:'../docs/resume-modules-desktop.png',fullPage:true});
});

test('改写超时恢复为可重试状态，重试后能够正常采纳',async({page})=>{
  const server=await setup(page,'fail-once');await generate(page);
  await expect(page.locator('.rw-failure')).toContainText('生成超时',{timeout:15000});
  await expect(page.locator('.rw-progress')).toHaveCount(0);
  await page.getByRole('button',{name:'重试生成',exact:true}).click();
  await expect(page.getByRole('button',{name:'采纳此建议',exact:true})).toBeEnabled({timeout:15000});
  expect(server.jobs()).toBe(2);
});

test('未生成候选内容明确说明原因，入队失败不会持续禁用页面',async({page})=>{
  await setup(page,'enqueue-failure');
  await page.getByRole('button',{name:'AI 优化建议',exact:true}).click();
  await expect(page.getByRole('button',{name:'采纳此建议',exact:true})).toBeDisabled();
  await expect(page.getByText('尚未生成候选内容',{exact:false})).toBeVisible();
  await page.getByRole('button',{name:'生成当前建议的改写',exact:true}).click();
  await expect(page.getByRole('alert')).toContainText('入队失败');
  await expect(page.getByRole('button',{name:'生成当前建议的改写',exact:true})).toBeEnabled();
});

test('原稿初始化不改文，模块表单识别教育和项目，字段编辑不会丢弃其他内容',async({page})=>{
  const server=await setup(page);
  await expect(page.getByLabel('姓名',{exact:true})).toHaveValue('张三');
  await expect(page.getByLabel('电话',{exact:true})).toHaveValue('13800000000');
  await expect(page.getByLabel('补充信息 / 未分类原文',{exact:true})).toHaveValue('QQ 12345');
  await expect(page.getByTitle('原始简历 PDF')).toHaveAttribute('src',/^blob:/);
  expect(server.rows()[0].revision).toBe(1);expect(server.rows()[0].content.documentText).toBe(originalText);
  await page.getByRole('navigation',{name:'简历内容模块'}).getByRole('button',{name:'教育背景',exact:true}).click();
  await expect(page.getByLabel('学校名称',{exact:true})).toHaveValue('示例大学');
  await page.getByLabel('学校名称',{exact:true}).fill('更新后的大学');
  await expect(page.locator('.rw-paper')).toContainText('更新后的大学');
  await expect.poll(()=>server.rows()[0].revision).toBe(2);
  expect(server.rows()[0].content.documentText).toContain('负责库存模块');
  const dims=await page.evaluate(()=>{const a=document.querySelector('.rw-editor')!,b=document.querySelector('.rw-preview')!;return[a.clientHeight,b.clientHeight,a.clientWidth,b.clientWidth];});
  expect(dims[0]).toBe(dims[1]);expect(dims[2]).toBe(dims[3]);
});

test('新增与删除经历、版本恢复、手机和深色布局均可用',async({page})=>{
  const server=await setup(page);
  const tabs=page.getByRole('navigation',{name:'简历内容模块'});
  await tabs.getByRole('button',{name:'项目经历',exact:true}).click();
  await page.getByRole('button',{name:'新增条目',exact:true}).click();
  await page.getByLabel('项目名称',{exact:true}).last().fill('新项目');
  await expect.poll(()=>server.rows()[0].content.documentText?.includes('新项目')).toBe(true);
  page.once('dialog',d=>d.accept());await page.getByRole('button',{name:'删除项目经历条目 2',exact:true}).click();
  await expect(page.getByLabel('项目名称',{exact:true})).toHaveCount(1);
  await expect(page.locator('.rw-heading [role=status]')).toHaveText('已保存至服务器');
  await page.getByRole('button',{name:'版本记录',exact:true}).click();
  await page.getByRole('button',{name:'恢复内容',exact:true}).last().click();await page.getByRole('button',{name:'恢复到编辑区',exact:true}).click();
  await page.setViewportSize({width:390,height:844});await page.evaluate(()=>document.documentElement.classList.add('dark'));
  expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true);
  await page.screenshot({path:'../docs/resume-modules-mobile.png',fullPage:true});
});

test('保存冲突保留字段输入，并提供重试入口',async({page})=>{
  await setup(page,'conflict');await page.getByLabel('姓名',{exact:true}).fill('未保存的姓名');
  await expect(page.getByRole('alert')).toContainText('其他窗口');
  await expect(page.getByLabel('姓名',{exact:true})).toHaveValue('未保存的姓名');
});

test('导出请求使用包含模块字段的已保存版本',async({page})=>{
  const server=await setup(page);await page.getByLabel('姓名',{exact:true}).fill('导出姓名');
  await expect.poll(()=>server.rows()[0].revision).toBe(2);
  await page.getByRole('button',{name:'导出简历',exact:true}).click();
  const request=page.waitForRequest(r=>r.url().includes('/versions/2/export'));const download=page.waitForEvent('download');
  await page.getByRole('button',{name:'下载 PDF 文档',exact:true}).click();await request;
  expect((await download).suggestedFilename()).toBe('简历-版本2.pdf');
  expect(server.rows()[0].content.layout?.basics.name).toBe('导出姓名');
});

test('重新生成期间采纳旧候选，后台完成不能覆盖已保存的新版本',async({page})=>{
  const server=await setup(page);await generate(page);
  await expect(page.getByRole('button',{name:'采纳此建议',exact:true})).toBeEnabled({timeout:15000});
  await page.getByRole('button',{name:'重新生成当前改写',exact:true}).click();
  await expect(page.locator('.rw-progress')).toBeVisible();
  await page.getByRole('button',{name:'采纳此建议',exact:true}).click();
  await expect.poll(()=>server.rows()[0].revision).toBe(2);
  await expect(page.locator('.rw-progress')).toHaveCount(0,{timeout:15000});
  await expect(page.locator('.rw-heading')).toContainText('版本 2');
  await expect(page.locator('.rw-paper')).toContainText('负责库存模块的接口设计与开发');
});

test('正文已损坏时提示校对，不将乱码猜成数字',async({page})=>{
  await setup(page);
  const corrupted=fixture();corrupted.content.documentText='英语（CET-�）、英语（CET-�）';
  await page.route('**/api/resumes/42/workbench/versions',route=>route.fulfill({json:{code:200,message:'success',data:[corrupted]}}));
  await page.reload();
  await expect(page.getByRole('alert')).toContainText('系统不会猜测替换成 4 或 6');
  await page.getByRole('alert').getByRole('button',{name:'校对原文',exact:true}).click();
  await expect(page.getByRole('heading',{name:'原稿文本',exact:true})).toBeVisible();
});
