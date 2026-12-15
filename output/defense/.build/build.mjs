import fs from 'node:fs/promises';
import {FileBlob,PresentationFile} from 'file:///C:/Program%20Files/WindowsApps/OpenAI.CodexPrimaryRuntime.v26-1123-915-0_26.1123.915.0_x64__3k8sg7r9htsxt/dependencies/node/node_modules/@oai/artifact-tool/dist/artifact_tool.mjs';
const p=await PresentationFile.importPptx(await FileBlob.load('C:/Users/72646/Desktop/muc27_07.pptx'));
const source=JSON.parse('null');
const rows=(await p.inspect({kind:'slide,textbox,shape,image',maxChars:300000})).ndjson.split('\n').filter(Boolean).map(JSON.parse);
function set(id,text,size,pos,color){let s=p.resolve(id);s.text=text;if(pos)s.position=pos;if(size)s.text.style={fontFamily:'Microsoft YaHei',fontSize:size,color:color||'#376092'};return s;}
function add(slide,text,x,y,w,h,size=23,color='#404040',bold=false){const s=slide.shapes.add({geometry:'textbox',position:{left:x,top:y,width:w,height:h},fill:'none',line:{fill:'none',width:0}});s.text=text;s.text.style={fontFamily:'Microsoft YaHei',fontSize:size,color,bold};return s;}
function editList(i,texts){const rs=rows.filter(r=>r.slideIndex===i&&r.kind==='textbox');rs.forEach((r,j)=>{if(texts[j]!==undefined)set(r.id,texts[j]);});}
editList(0,['▶汇报人：待填写','面向计算机类岗位求职者的\n智能模拟面试平台','InterviewGuide · 课程项目答辩','▶日期：待填写']);
set('sh/9wn2lcja','面向计算机类岗位求职者的\n智能模拟面试平台',38,{left:38,top:130,width:800,height:135},'#FFFFFF');
set('sh/8ve1s72p','InterviewGuide · 课程项目答辩',22,{left:42,top:295,width:600,height:40},'#FFFFFF');
set('sh/m9wjqxkz','▶汇报人：待填写',22,{left:28,top:448,width:300,height:40},'#555555');
set('sh/vypknm1g','▶日期：待填写',22,{left:340,top:448,width:300,height:40},'#555555');
editList(3,['为什么做这个项目','面向计算机类岗位求职者的日常面试准备','知识点会了，面试却讲不清；\n练习、反馈与资料复习常常分散。','从“刷题”到“练表达”','没人追问项目细节，\n难以模拟真实问答。','缺少练习伙伴','答完不知道哪里不足，\n复习缺少明确方向。','缺少具体反馈']);
set('sh/98729sb6','从“刷题”到“练表达”',30);
set('sh/87y1gnul','知识点会了，面试却讲不清；\n练习、反馈与资料复习常常分散。',23,{left:36,top:215,width:505,height:90},'#505050');
set('sh/6103ahcz','没人追问项目细节，\n难以模拟真实问答。',21);
set('sh/hwb69gvm','答完不知道哪里不足，\n复习缺少明确方向。',21);
editList(4,['用户需求与核心功能','让准备、练习、复盘形成连续流程','简历分析','上传简历并解析要点\n了解经历中的可考察点','岗位模拟面试','选择岗位方向与难度\n支持文字、语音练习','评估反馈','查看总分与逐题评价\n定位优势和改进方向','知识库专项练习','上传学习资料\n用于检索问答和专项题库']);
for(const r of rows.filter(r=>r.slideIndex===4&&r.kind==='textbox'&&r.position.top>350))set(r.id,({ 'sh/5sril07y':'上传简历并解析要点\n了解经历中的可考察点','sh/mh8byxc7':'选择岗位方向与难度\n支持文字、语音练习','sh/yt8budwb':'查看总分与逐题评价\n定位优势和改进方向','sh/fmxcbyxc':'上传学习资料\n用于检索问答和专项题库'})[r.id],20);
// Reuse the template slide and its shared background, replace the body with real UI evidence.
const s4=p.slides.items[7];
p.delete(rows.filter(r=>r.slideIndex===7&&r.id&&r.kind!=='slide'&&r.position?.top>110).map(r=>r.id));
set('sh/psfyhsbq','模拟面试：按目标岗位练习');set('sh/2pozmdsf','真实运行界面 · localhost:5173/interview-hub');
add(s4,'选择方向与难度',28,150,270,40,27,'#376092',true);
add(s4,'后端、前端等岗位方向\n按准备程度配置练习',28,201,265,78,22);
add(s4,'回答与追问',28,315,270,40,27,'#376092',true);
add(s4,'支持文字或语音作答\n围绕回答继续深入考察',28,367,265,86,22);
s4.images.add({blob:new Uint8Array(await fs.readFile('../assets/interview-hub.jpg')),contentType:'image/jpeg',position:{left:320,top:140,width:616,height:331},fit:'contain',alt:'通过 computer-use 截取的 InterviewGuide 面试配置真实运行页面'});
editList(11,['评估与知识库：让练习有反馈','已实现的反馈与资料复习能力','总分与逐题评价','查看整体表现与每题评价\n对照作答发现知识薄弱点','优势与改进建议','总结表现较好的方面\n明确下一次练习的方向','学习资料检索','文档分块与向量化\n检索相关内容辅助问答','知识库专项题库','从资料生成题目与追问\n支持专项练习与评估']);
// Keep the four-image template layout; use the original campus photos as decorative imagery.
for(const r of rows.filter(r=>r.slideIndex===11&&r.kind==='textbox'&&r.position.top>170&&r.position.height>80))p.resolve(r.id).text.style={fontFamily:'Microsoft YaHei',fontSize:20,color:'#444444'};
editList(14,['系统实现：界面、业务与 AI 协作','前后端分离 · 异步处理耗时任务','React + TypeScript\n负责页面与交互','Spring Boot + Spring AI\n编排面试、模型调用与评估','Redis Stream\n异步处理分析与向量化','应用与业务','PostgreSQL + pgvector\n保存业务数据与资料向量','RustFS / S3\n存放简历、文档等文件','结构化评估结果\n支持逐题反馈与报告导出','数据与结果']);
for(const r of rows.filter(r=>r.slideIndex===14&&r.kind==='textbox'&&r.position.height<60&&r.position.top>220))p.resolve(r.id).text.style={fontFamily:'Microsoft YaHei',fontSize:20,color:'#404040'};
editList(15,['总结与小组分工','围绕准备、练习、反馈与再练习组织功能','成员：待填写\n职责：待填写','需求与设计','成员：待填写\n职责：待填写','前端实现','成员：待填写\n职责：待填写','后端与 AI','成员：待填写\n职责：待填写','测试与联调']);
for(const r of rows.filter(r=>r.slideIndex===15&&r.kind==='textbox'&&r.position.top>210))p.resolve(r.id).text.style={fontFamily:'Microsoft YaHei',fontSize:21,color:'#555555'};
add(p.slides.items[15],'感谢聆听，敬请指正',275,302,500,42,27,'#376092',true);
// Fit concise copy to the source template instead of shrinking dense paragraphs.
set('sh/98729sb6','会知识，也要会表达',30);
set('sh/729kjmtk','缺少伙伴',24,undefined,'#FFFFFF');set('sh/gv25gbe1','反馈不足',24,undefined,'#FFFFFF');
set('sh/87y1gnul','知识点会了，面试却讲不清；\n练习、反馈与资料复习常常分散。',23,undefined,'#555555');
set('sh/6103ahcz','缺少项目追问\n难练真实问答',21);set('sh/hwb69gvm','不清楚回答短板\n难确定复习方向',21);
set('sh/5sril07y','解析简历要点\n梳理经历考察点',20);
set('sh/fmxcbyxc','上传学习资料\n检索问答与出题',20);
set('sh/psfyhsbq','模拟面试：按目标岗位练习',32,{left:24,top:27.85,width:800,height:48.33});
set('sh/4zuh8fqh','查看整体表现\n定位每题薄弱点',20);
set('sh/q1wzap8n','总结个人优势\n明确改进方向',20);
set('sh/n65gru50','文档分块与向量化\n检索资料辅助问答',20);
set('sh/psnytkn6','生成题目与追问\n专项练习与评估',20);
set('sh/mdg7294b','Spring Boot + Spring AI\n编排出题与评估',18);
const notes=[
'【12秒】各位老师好，我们小组的课程项目是面向计算机类岗位求职者的智能模拟面试平台 InterviewGuide。下面主要介绍为什么做、用户需要什么，以及已经实现的功能。',
'【35秒】我们关注的是计算机类求职者的面试准备过程。这类岗位既考察知识，也考察对项目经历的表达。准备时容易出现三个问题：知识点看过，但不能完整讲清；独自刷题，缺少追问项目细节的练习伙伴；答完以后，没有具体反馈，不知道下一步该补什么。因此，我们希望把资料准备、模拟作答和结果复盘连接起来，提供可以反复使用的练习环境。',
'【38秒】围绕这些需求，我们组织了四类功能。第一是简历分析，解析经历并帮助梳理考察点。第二是岗位模拟面试，根据方向和难度练习，支持文字与语音。第三是评估反馈，给出整体和逐题评价、优势及改进建议。第四是知识库专项练习，把自己的学习资料用于检索问答和题库生成。这些功能共同服务于练习过程，而不是只给用户一份题目列表。',
'【50秒】这里展示的是当前项目的真实运行页面。用户首先选择面试方向，例如后端或者前端，再配置难度和练习方式，也可以关联简历，让题目更贴近个人经历。文字模式适合整理思路，语音模式侧重口头表达。进入会话后，系统记录作答，并支持围绕回答继续追问，让练习从单题回答延伸到多轮问答。页面右侧会汇总本次配置，用户能在开始前确认练习目标。这一流程主要解决缺少面试练习伙伴的问题。',
'【42秒】练习结束后，系统生成评估结果，不仅提供总分，还保留逐题评价、优势和改进建议，帮助用户理解哪里需要继续准备。对于资料复习，系统支持上传文档、分块和向量化，检索相关内容辅助问答，也能生成专项题库并进行练习。这样，用户可以先通过面试发现薄弱点，再回到资料和专项题目中补充学习。这里介绍的是已实现的能力，当前本地知识库尚未上传资料。',
'【38秒】实现上，前端采用 React 和 TypeScript，负责页面与交互；后端使用 Spring Boot，通过 Spring AI 接入模型，编排出题、作答与评估。PostgreSQL 保存业务数据，pgvector 保存资料向量，RustFS 保存文件。简历分析和文档向量化等耗时任务由 Redis Stream 异步处理。我们将业务记录和模型输出结合，形成可查看、可复盘的练习过程。',
'【25秒】小组分工将在这里按实际成员补充，涵盖需求设计、前端、后端与 AI，以及测试联调。项目已经围绕准备、练习、反馈和再练习组织了主要功能，后续仍需要继续改善语音交互体验，并通过更多真实练习验证评价质量。以上是我们的汇报，谢谢各位老师。'
];
const selected=[0,3,4,7,11,14,15]; selected.forEach((i,j)=>{p.slides.items[i].speakerNotes.text=notes[j]+'\n\n依据：项目 README.md；InterviewController.java；ResumeController.java；KnowledgeBaseInterviewController.java。界面截图由 computer-use 获取。个人姓名、日期与分工待用户补充。';});
p.slides.keep(selected);
await fs.mkdir('../预览',{recursive:true});
for(let i=0;i<7;i++)await fs.writeFile(`../预览/第${i+1}页.png`,new Uint8Array(await(await p.export({slide:p.slides.items[i],format:'png',scale:1.5})).arrayBuffer()));
await(await PresentationFile.exportPptx(p)).save('candidate.pptx');
await fs.writeFile('../四分钟讲稿.md','# InterviewGuide 四分钟答辩讲稿\n\n总时长约 4 分钟，建议按正常语速排练。姓名、日期及小组分工请根据实际情况补充。\n\n'+notes.map((x,i)=>`## 第 ${i+1} 页\n\n${x}`).join('\n\n'));
console.log('built 7 slides');
