import path from 'node:path';
import fs from 'node:fs/promises';
import {constants} from 'node:fs';
// Windows workspace disallows hard links; publish with exclusive copying.
fs.link = async (source,destination) => fs.copyFile(source,destination,constants.COPYFILE_EXCL);
import {finalizePresentation} from 'file:///C:/Users/72646/.codex/plugins/cache/openai-primary-runtime/presentations/26.1123.11515/skills/presentations/container_tools/artifact_tool_utils.mjs';
const skill='C:/Users/72646/.codex/plugins/cache/openai-primary-runtime/presentations/26.1123.11515/skills/presentations';
const root=path.resolve('..');
console.log(await finalizePresentation({workspaceDir:root,candidatePath:path.resolve('candidate.pptx'),finalPath:path.join(root,'交付','InterviewGuide课程答辩.pptx'),pythonExecutable:'C:/Program Files/WindowsApps/OpenAI.CodexPrimaryRuntime.v26-1123-915-0_26.1123.915.0_x64__3k8sg7r9htsxt/dependencies/python/python.exe',integrityValidatorPath:path.join(skill,'container_tools/inspect_presentation_package_integrity.py'),layoutValidatorPath:path.join(skill,'container_tools/inspect_presentation_layout_geometry.py'),layoutArgs:['--expected-slide-size-emu','9144000,5143500','--validate-bullet-geometry','--validate-heading-fit'],explicitTotalSlideCount:7,requiredNativeTableOwnerSlides:[],requiredNativeChartOwnerSlides:[],verifyArtifactToolImport:true,receiptPath:path.resolve('validation.json')}));

