import assert from 'node:assert/strict';
import test from 'node:test';
import { applyRewrite, contentText, parseResumeLayout, patchState, serializeLayout, withLayout } from './resumeLayout.ts';
import type { ResumeContent, RewriteSuggestion } from '../types/resumeWorkbench.ts';
const raw: ResumeContent = { name:'',role:'',contact:'',summary:'',skills:'',experience:'',education:'',other:'',documentText:'张三 男\n手机 13800000000\n邮箱 zhang@example.com\nQQ 12345\n教育背景\n某大学 2022.09 至 2026.06\n计算机科学 | 本科\n相关课程 数据结构\n专业技能\n熟悉 Java\n熟悉 Redis\n项目经历\n抽奖系统 2025.01 至 2026.01\n技术栈 Spring Boot\n负责库存模块' };
test('本地模块识别保留原文及未分类内容',()=>{
 const before=contentText(raw); const layout=parseResumeLayout(raw);
 assert.equal(contentText(raw),before); assert.equal(layout.basics.name,'张三');assert.equal(layout.basics.phone,'13800000000');
 assert.match(layout.basics.notes,/QQ 12345/);assert.equal(layout.sections[0].entries[0].title,'某大学');
 assert.equal(layout.sections[0].entries[0].startDate,'2022.09'); assert.equal(layout.sections[2].entries[0].title,'抽奖系统');
 assert.match(serializeLayout(layout),/相关课程 数据结构/);
});
test('字段编辑与正文数据源一致',()=>{
 const layout=parseResumeLayout(raw); layout.basics.email='new@example.com';
 const edited=withLayout(raw,layout);assert.match(edited.documentText!,/new@example.com/);assert.match(edited.documentText!,/负责库存模块/);
 assert.equal(edited.documentText,serializeLayout(edited.layout!));
 assert.match(edited.documentText!,/负责库存模块/);
});
test('局部采纳保留其他字段，防止重复应用',()=>{
 const layout=parseResumeLayout(raw);layout.basics.name='李四';const edited=withLayout(raw,layout);
 const patch: RewriteSuggestion={id:'one',field:'documentText',issue:'贡献',before:'负责库存模块',after:'负责库存模块的接口开发',missingInformation:''};
 assert.equal(patchState(edited,patch),'ready');const applied=applyRewrite(edited,patch);
 assert.equal(parseResumeLayout(applied).basics.name,'李四');assert.match(applied.documentText!,/负责库存模块的接口开发/);
 assert.equal(patchState(applied,patch),'applied');assert.throws(()=>applyRewrite(applied,patch));
});
test('重复和失效的片段不能被替换',()=>{
 const patch: RewriteSuggestion={id:'x',field:'documentText',issue:'',before:'重复',after:'替换',missingInformation:''};
 assert.equal(patchState({...raw,documentText:'重复，重复'},patch),'stale');
 assert.throws(()=>applyRewrite({...raw,documentText:'已修改'},patch));
});

test('兼容日期拆分全部项目、角色和实习，不把后续经历塞进第一条',()=>{
 const content={...raw,documentText:'张三 男\n项⽬经历\n支付系统  Java后端开发 2023-10 ⾄ 2024-02\n项⽬描述：支付业务\n抽奖系统  Java后端开发 2024-05 ⾄ 2024-10\n项目职责：库存模块\n学习平台  后端开发 2023-10 ⾄ 2024-12\n负责课程模块\n⼯作经历\n某科技有限公司\n算法研究工程师 2023-06 ⾄ 2023-09\n在实习期间负责接口开发\n竞赛经历\n编程比赛省赛一等奖'};
 const layout=parseResumeLayout(content);
 const projects=layout.sections.find(section=>section.kind==='projects')!;
 assert.equal(projects.entries.length,3);assert.equal(projects.entries[0].title,'支付系统');assert.equal(projects.entries[0].subtitle,'Java后端开发');
 assert.equal(projects.entries[0].startDate,'2023-10');assert.equal(projects.entries[2].endDate,'2024-12');
 const intern=layout.sections.find(section=>section.kind==='internship')!;
 assert.equal(intern.entries.length,1);assert.equal(intern.entries[0].title,'某科技有限公司');assert.equal(intern.entries[0].subtitle,'算法研究工程师');
 assert.match(serializeLayout(layout),/编程比赛省赛一等奖/);
});
test('新增、删除模块和条目后，空字段和条目身份在重读时保留',()=>{
 const layout=parseResumeLayout(raw); const project=layout.sections.find(s=>s.kind==='projects')!;
 project.entries.push({id:'new-project',title:'新项目',subtitle:'后端开发',startDate:'2026.01',endDate:'2026.05',details:'真实职责'});
 layout.sections.push({id:'custom',kind:'custom-example',title:'开源贡献',entries:[{id:'opensource',title:'开源项目',subtitle:'',startDate:'',endDate:'',details:'贡献文档'}]});
 const added=withLayout(raw,layout);assert.equal(parseResumeLayout(added).sections.find(s=>s.kind==='projects')!.entries.length,2);
 project.entries=project.entries.filter(e=>e.id==='new-project');
 const removed=withLayout(added,{...layout,sections:layout.sections.filter(s=>s.kind!=='education')});
 assert.equal(parseResumeLayout(removed).sections.some(s=>s.kind==='education'),false);
 assert.match(removed.documentText!,/新项目/);assert.doesNotMatch(removed.documentText!,/抽奖系统/);assert.match(removed.documentText!,/开源贡献/);
});

test('持续至今的经历正确识别日期',()=>{
 const layout=parseResumeLayout({...raw,documentText:'项目经历\n持续维护项目 2023.09 至今\n真实维护职责'});
 assert.equal(layout.sections[0].entries[0].startDate,'2023.09');assert.equal(layout.sections[0].entries[0].endDate,'至今');
});

test('旧的单片段术语建议采纳时也覆盖所有模块和所有出现位置',()=>{
 const content={...raw,documentText:'专业技能\n熟悉Springboot与MySql\n项目经历\n使用SpringBoot和nacos、xx-job\nCET-4 CET-6'};
 const patch:RewriteSuggestion={id:'terms',field:'documentText',issue:'技术术语大小写不一致',before:'nacos、xx-job',after:'Nacos、XXL-JOB',missingInformation:'统一修正为规范名称'};
 const updated=applyRewrite(content,patch);
 assert.match(updated.documentText!,/Spring Boot与MySQL/);assert.match(updated.documentText!,/Spring Boot和Nacos、XXL-JOB/);
 assert.match(updated.documentText!,/CET-4 CET-6/);assert.equal(patchState(updated,patch),'applied');
});
