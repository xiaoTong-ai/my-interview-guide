import fs from 'node:fs/promises';
import {FileBlob,PresentationFile} from 'file:///C:/Program%20Files/WindowsApps/OpenAI.CodexPrimaryRuntime.v26-1123-915-0_26.1123.915.0_x64__3k8sg7r9htsxt/dependencies/node/node_modules/@oai/artifact-tool/dist/artifact_tool.mjs';
const p=await PresentationFile.importPptx(await FileBlob.load('C:/Users/72646/Desktop/muc27_07.pptx'));
console.log('imported',p.slides.items.length);
await fs.writeFile('template-inspect.txt',(await p.inspect({kind:'slide,textbox,image',maxChars:100000})).ndjson);
for(let i=0;i<p.slides.items.length;i++){
try {await fs.writeFile(`template-${i+1}.png`,new Uint8Array(await (await p.export({slide:p.slides.items[i],format:'png',scale:0.8})).arrayBuffer()));}catch(e){console.log(i,e.message)}
}
