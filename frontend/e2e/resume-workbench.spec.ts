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
async function setup(page: Page, mode: 'success'|'fail-once'|'conflict'|'empty'|'enqueue-failure'|'continuous'|'slow-analysis'='success', text=originalText) {
  await mockAuthenticatedUser(page);
  const initial=fixture();initial.content.documentText=text;
  if(mode==='continuous')initial.analysis!.suggestions!.push({category:'技能',priority:'中',issue:'改善技能表达',recommendation:'改善 Java 表达'});
  let rows: ResumeRevision[]= mode === 'empty' ? [] : [initial]; let jobs=0;let polls=0;let analysisPolls=0;
  let target=initial; const rewriteTargets:number[]=[];
  await page.route('**/api/resumes/42/detail',r=>r.fulfill({json:{code:200,message:'success',data:{id:42,filename:'原稿.pdf',resumeText:text,analyses:[],interviews:[]}}}));
  await page.route('**/api/resumes/42/workbench**',async route=>{
    const url=new URL(route.request().url());const method=route.request().method();
    const success=(data:unknown)=>route.fulfill({json:{code:200,message:'success',data}});
    if(url.pathname.endsWith('/original'))return route.fulfill({body:Buffer.from('%PDF-1.4\n%%EOF'),contentType:'application/pdf'});
    if(url.pathname.endsWith('/preview'))return route.fulfill({body:Buffer.from('%PDF-1.4\n%%EOF'),contentType:'application/pdf'});
    if(url.pathname.endsWith('/export'))return route.fulfill({body:Buffer.from('saved document'),contentType:'application/pdf'});
    if(url.pathname.endsWith('/rewrite')){
      const index=Number(url.searchParams.get('suggestionIndex'));jobs++;polls=0;
      const source=rows.find(row=>row.revision===Number(url.pathname.split('/').at(-2)))!;
      expect(route.request().postDataJSON().expectedAdvice).toEqual(source.analysis!.suggestions![index]);
      target=rows.find(row=>row.revision===Number(url.searchParams.get('contentRevision')))!;
      expect(target).toBeTruthy();rewriteTargets.push(target.revision);
      if(mode==='enqueue-failure')return route.fulfill({json:{code:2007,message:'改写任务入队失败，请稍后重试',data:null}});
      source.rewriteTask={status:'PENDING',suggestionIndex:index,error:null,startedAt:new Date().toISOString()};
      return success(source);
    }
    if(url.pathname.endsWith('/analyze')){
      const row=rows.find(row=>row.revision===Number(url.pathname.split('/').at(-2)))!;
      row.status='PENDING';analysisPolls=0;return success(null);
    }
    if(/\/versions\/\d+$/.test(url.pathname)){
      const version=Number(url.pathname.split('/').at(-1));const row=rows.find(r=>r.revision===version)!;
      if(row.status==='PENDING'||row.status==='PROCESSING'){
        analysisPolls++;
        if(analysisPolls>=2){row.status='COMPLETED';row.analysis={...initial.analysis!,overallScore:88,summary:'新版本分析完成'};}
      }
      if(['PENDING','PROCESSING'].includes(row.rewriteTask?.status??'')){
        polls++;
        if(mode==='fail-once'&&jobs===1)row.rewriteTask={...row.rewriteTask!,status:'FAILED',error:'生成超时，请重试或自行编辑'};
        else if(polls>=2){
          const index=row.rewriteTask!.suggestionIndex!;
          row.rewriteTask={...row.rewriteTask!,status:'COMPLETED'};
          const before=index===1?'熟悉 Java':target.content.documentText!.includes('负责库存模块的接口设计与开发')?'负责库存模块的接口设计与开发':'负责库存模块';
          const after=index===1?'掌握 Java 基础':before==='负责库存模块'?'负责库存模块的接口设计与开发':'负责库存接口设计、开发与维护';
          row.suggestions=[...row.suggestions.filter(item=>item.suggestionIndex!==index),{id:`patch-${jobs}`,suggestionIndex:index,field:'documentText',issue:initial.analysis!.suggestions![index].issue,before,after,missingInformation:'说明本人负责的接口与业务链路。'}];
        }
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
  return { rows:()=>rows,jobs:()=>jobs,rewriteTargets:()=>rewriteTargets };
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
  await expect(page.getByTitle('原模板简历 PDF')).toHaveAttribute('src',/^blob:/);
  await expect(page.locator('.rw-paper')).toHaveCount(0);
  await expect(page.getByRole('button',{name:'已采纳',exact:true})).toBeDisabled();
  await expect.poll(()=>server.rows()[0].revision).toBe(2);
  expect(server.rows()[0].content.documentText).toContain('负责库存模块的接口设计与开发');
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
  await expect(page.getByTitle('原模板简历 PDF')).toHaveAttribute('src',/^blob:/);
  expect(server.rows()[0].revision).toBe(1);expect(server.rows()[0].content.documentText).toBe(originalText);
  await page.getByRole('navigation',{name:'简历内容模块'}).getByRole('button',{name:'教育背景',exact:true}).click();
  await expect(page.getByLabel('学校名称',{exact:true})).toHaveValue('示例大学');
  await page.getByLabel('学校名称',{exact:true}).fill('更新后的大学');
  await expect(page.getByTitle('原模板简历 PDF')).toHaveAttribute('src',/^blob:/);
  await expect.poll(()=>server.rows()[0].revision).toBe(2);
  expect(server.rows()[0].content.documentText).toContain('负责库存模块');
  const dims=await page.evaluate(()=>{const a=document.querySelector('.rw-editor')!,b=document.querySelector('.rw-preview')!;return[a.clientHeight,b.clientHeight,a.clientWidth,b.clientWidth];});
  expect(dims[0]).toBe(dims[1]);expect(dims[2]).toBe(dims[3]);
});

test('原文编辑继续可用，取消模板选择但允许编辑模块',async({page})=>{
  const server=await setup(page);
  await expect(page.getByRole('combobox')).toHaveCount(0);
  await expect(page.getByRole('button',{name:'自定义模块',exact:true})).toBeVisible();
  await page.getByRole('navigation',{name:'简历内容模块'}).getByRole('button',{name:'原文编辑',exact:true}).click();
  await page.getByLabel('原稿正文（仅修改文字）',{exact:true}).fill(originalText.replace('熟悉 Java','掌握 Java'));
  await expect.poll(()=>server.rows()[0].content.documentText).toBe(originalText.replace('熟悉 Java','掌握 Java'));
  await expect(page.getByTitle('原模板简历 PDF')).toHaveAttribute('src',/^blob:/);
  await page.setViewportSize({width:390,height:844});
  expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true);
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
  expect(server.rows()[0].content.documentText).toContain('负责库存模块');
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
  await expect(page.getByTitle('原模板简历 PDF')).toHaveAttribute('src',/^blob:/);
  await expect(page.locator('.rw-paper')).toHaveCount(0);
});

test('正文已损坏时提示校对，不将乱码猜成数字',async({page})=>{
  await setup(page);
  const corrupted=fixture();corrupted.content.documentText='英语（CET-�）、英语（CET-�）';
  await page.route('**/api/resumes/42/workbench/versions',route=>route.fulfill({json:{code:200,message:'success',data:[corrupted]}}));
  await page.reload();
  await expect(page.getByRole('alert')).toContainText('无法验证的字符请对照原稿校正');
  await page.getByRole('alert').getByRole('button',{name:'校对原文',exact:true}).click();
  await expect(page.getByRole('heading',{name:'原稿文本',exact:true})).toBeVisible();
});

test('原模板不支持候选时不能显示采纳成功或保存成另一套模板',async({page})=>{
  const server=await setup(page);
  await page.route('**/api/resumes/42/workbench/preview',r=>r.fulfill({json:{code:400,message:'原文件嵌入字体缺少新增字符',data:null}}));
  await generate(page);
  const adopt=page.getByRole('button',{name:'采纳此建议',exact:true});
  await expect(adopt).toBeEnabled({timeout:15000}); await adopt.click();
  await expect(page.getByRole('alert')).toContainText('原文件嵌入字体缺少新增字符');
  expect(server.rows()[0].content.documentText).toBe(originalText);
  expect(server.rows()[0].revision).toBe(1);
  await expect(page.locator('.rw-paper')).toHaveCount(0);
});

test('三个项目与实习经历完整分栏，项目角色及日期均识别',async({page})=>{
  const multi=originalText.replace('抽奖系统 2025.01 至 2026.01\n技术栈 Spring Boot\n负责库存模块',
    '支付系统  Java后端开发 2023-10 ⾄ 2024-02\n项⽬描述：支付业务\n抽奖系统  Java后端开发 2024-05 ⾄ 2024-10\n项目职责：库存模块\n学习平台  后端开发 2023-10 ⾄ 2024-12\n负责课程模块\n⼯作经历\n某科技有限公司\n算法研究工程师 2023-06 ⾄ 2023-09\n在实习期间负责接口开发');
  await setup(page,'success',multi);
  const tabs=page.getByRole('navigation',{name:'简历内容模块'});
  await tabs.getByRole('button',{name:'项目经历',exact:true}).click();
  await expect(page.getByLabel('项目名称',{exact:true})).toHaveCount(3);
  await expect(page.getByLabel('项目名称',{exact:true}).nth(0)).toHaveValue('支付系统');
  await expect(page.getByLabel('开始时间',{exact:true}).nth(1)).toHaveValue('2024-05');
  await expect(page.getByLabel('技术栈 / 项目角色',{exact:true}).nth(2)).toHaveValue('后端开发');
  await tabs.getByRole('button',{name:'实习经历',exact:true}).click();
  await expect(page.getByLabel('单位 / 经历名称',{exact:true})).toHaveValue('某科技有限公司');
  await expect(page.getByLabel('职位 / 角色',{exact:true})).toHaveValue('算法研究工程师');
});

test('项目条目、描述块与自定义模块可以增删并保存，历史版本保留',async({page})=>{
  const server=await setup(page);
  const tabs=page.getByRole('navigation',{name:'简历内容模块'});
  await tabs.getByRole('button',{name:'项目经历',exact:true}).click();
  await page.getByRole('button',{name:'新增条目',exact:true}).click();
  await expect(page.getByLabel('项目名称',{exact:true})).toHaveCount(2);
  await page.getByLabel('项目名称',{exact:true}).last().fill('新增真实项目');
  await page.getByLabel('添加内容块',{exact:true}).last().selectOption('项目描述');
  await page.getByLabel('项目描述',{exact:true}).fill('新增项目描述和业务职责');
  await page.getByLabel('添加内容块',{exact:true}).last().selectOption('项目成果');
  await page.getByLabel('项目成果',{exact:true}).fill('本人核实的真实成果');
  await expect.poll(()=>server.rows()[0].content.layout?.sections.find(s=>s.kind==='projects')?.entries.length).toBe(2);
  page.once('dialog',d=>d.accept());
  await page.getByRole('button',{name:'删除项目成果块 2-2',exact:true}).click();
  await expect(page.getByLabel('项目成果',{exact:true})).toHaveCount(0);
  page.once('dialog',d=>d.accept());
  await page.getByRole('button',{name:'删除项目经历条目 1',exact:true}).click();
  await expect(page.getByLabel('项目名称',{exact:true})).toHaveValue('新增真实项目');
  await page.getByRole('button',{name:'自定义模块',exact:true}).click();
  await page.getByLabel('模块名称',{exact:true}).fill('开源贡献');
  await page.getByRole('button',{name:'添加模块',exact:true}).click();
  await page.getByLabel('单位 / 经历名称',{exact:true}).fill('开源组件');
  await expect.poll(()=>server.rows()[0].content.documentText?.includes('开源贡献')).toBe(true);
  page.once('dialog',d=>d.accept());
  await page.getByRole('button',{name:'删除开源贡献模块',exact:true}).click();
  await expect(tabs.getByRole('button',{name:'开源贡献',exact:true})).toHaveCount(0);
  await expect.poll(()=>server.rows()[0].content.layout?.sections.some(s=>s.title==='开源贡献')).toBe(false);
  expect(server.rows().some(row=>row.content.layout?.sections.some(s=>s.title==='开源贡献'))).toBe(true);
});

test('自动保存后仍可确认保存，并可下载 Word 文档',async({page})=>{
  await setup(page);
  await page.getByLabel('姓名',{exact:true}).fill('保存测试姓名');
  await expect(page.locator('.rw-heading [role=status]')).toHaveText('已保存至服务器');
  const saved=page.getByRole('button',{name:'已保存',exact:true});await expect(saved).toBeEnabled();await saved.click();
  await expect(page.getByText('当前修改已保存至服务器。',{exact:true})).toBeVisible();
  await page.getByRole('button',{name:'导出简历',exact:true}).click();
  const download=page.waitForEvent('download');
  await page.getByRole('button',{name:'下载可编辑 Word 文档 (.docx)',exact:true}).click();
  expect((await download).suggestedFilename()).toMatch(/\.docx$/);
});

test('连续采纳不同建议与再次改写同一段均无需重新分析',async({page})=>{
  const server=await setup(page,'continuous');
  let analyses=0;page.on('request',request=>{if(request.url().endsWith('/analyze'))analyses++;});
  await generate(page);
  const adopt=page.getByRole('button',{name:'采纳此建议',exact:true});
  await expect(adopt).toBeEnabled({timeout:15000});await adopt.click();
  await expect.poll(()=>server.rows()[0].revision).toBe(2);
  await page.locator('.rw-suggestions button').nth(1).click();
  await expect(page.getByRole('button',{name:'生成当前建议的改写',exact:true})).toBeEnabled();
  await page.getByRole('button',{name:'生成当前建议的改写',exact:true}).click();
  await expect(adopt).toBeEnabled({timeout:15000});await adopt.click();
  await expect.poll(()=>server.rows()[0].revision).toBe(3);
  expect(server.rows()[0].content.documentText).toContain('负责库存模块的接口设计与开发');
  expect(server.rows()[0].content.documentText).toContain('掌握 Java 基础');
  await page.locator('.rw-suggestions button').nth(0).click();
  await page.getByRole('button',{name:'重新生成当前改写',exact:true}).click();
  await expect(adopt).toBeEnabled({timeout:15000});await adopt.click();
  await expect.poll(()=>server.rows()[0].revision).toBe(4);
  expect(server.rows()[0].content.documentText).toContain('负责库存接口设计、开发与维护');
  expect(server.rows()[0].content.documentText).toContain('掌握 Java 基础');
  expect(server.rewriteTargets()).toEqual([1,2,3]);expect(analyses).toBe(0);
});

test('未保存的手动输入在生成前自动保存，继续沿用旧报告',async({page})=>{
  const server=await setup(page);
  await page.getByLabel('姓名',{exact:true}).fill('连续编辑姓名');
  await generate(page);
  expect(server.rewriteTargets()).toEqual([2]);
  expect(server.rows()[0].content.documentText).toContain('连续编辑姓名');
  await expect(page.getByRole('button',{name:'采纳此建议',exact:true})).toBeEnabled({timeout:15000});
});

test('分析期间继续编辑保存，返回报告标明旧版本且不能覆盖新内容',async({page})=>{
  const server=await setup(page,'slow-analysis');
  await page.getByLabel('姓名',{exact:true}).fill('待分析姓名');
  await page.getByRole('button',{name:'重新分析',exact:true}).click();
  await expect(page.locator('.rw-context')).toContainText('版本 2 正在分析');
  await expect(page.getByRole('button',{name:'正在分析',exact:true})).toBeDisabled();
  await page.getByRole('button',{name:'编辑内容',exact:true}).click();
  await page.getByLabel('姓名',{exact:true}).fill('分析期间新姓名');
  await expect.poll(()=>server.rows()[0].revision).toBe(3);
  await expect(page.getByRole('button',{name:'重新分析',exact:true})).toBeEnabled();
  await expect(page.locator('.rw-context')).toContainText('当前建议来自版本 2',{timeout:15000});
  await expect(page.locator('.rw-context')).toContainText('历史评分');
  await expect(page.getByLabel('姓名',{exact:true})).toHaveValue('分析期间新姓名');
  await expect(page.locator('.rw-heading')).toContainText('版本 3');
  await generate(page);
  expect(server.rewriteTargets()).toEqual([3]);
  await expect(page.getByRole('button',{name:'采纳此建议',exact:true})).toBeEnabled({timeout:15000});
});

test('保存请求进行期间新增输入会继续保存，改写读取最终版本',async({page})=>{
  const server=await setup(page);
  let release:()=>void=()=>{};
  const gate=new Promise<void>(resolve=>{release=resolve;});
  let entered:()=>void=()=>{};
  const started=new Promise<void>(resolve=>{entered=resolve;});
  await page.route('**/api/resumes/42/workbench',async route=>{
    if(route.request().method()==='PUT'){entered();await gate;}
    await route.fallback();
  });
  await page.getByLabel('姓名',{exact:true}).fill('第一次输入');
  await started;
  await page.getByLabel('姓名',{exact:true}).fill('保存中新增输入');
  await page.getByRole('button',{name:'AI 优化建议',exact:true}).click();
  await page.getByRole('button',{name:'生成当前建议的改写',exact:true}).click();
  release();
  await expect.poll(()=>server.rewriteTargets().length).toBe(1);
  expect(server.rows()[0].content.documentText).toContain('保存中新增输入');
  expect(server.rewriteTargets()[0]).toBe(server.rows()[0].revision);
});
