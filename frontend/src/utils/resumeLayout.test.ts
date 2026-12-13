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
});
test('局部采纳保留其他字段，防止重复应用',()=>{
 const layout=parseResumeLayout(raw);layout.basics.name='李四';const edited=withLayout(raw,layout);
 const patch: RewriteSuggestion={id:'one',field:'documentText',issue:'贡献',before:'负责库存模块',after:'负责库存模块的接口开发',missingInformation:''};
 assert.equal(patchState(edited,patch),'ready');const applied=applyRewrite(edited,patch);
 assert.equal(applied.layout!.basics.name,'李四');assert.match(applied.documentText!,/负责库存模块的接口开发/);
 assert.equal(patchState(applied,patch),'applied');assert.throws(()=>applyRewrite(applied,patch));
});
test('重复和失效的片段不能被替换',()=>{
 const patch: RewriteSuggestion={id:'x',field:'documentText',issue:'',before:'重复',after:'替换',missingInformation:''};
 assert.equal(patchState({...raw,documentText:'重复，重复'},patch),'stale');
 assert.throws(()=>applyRewrite({...raw,documentText:'已修改'},patch));
});
