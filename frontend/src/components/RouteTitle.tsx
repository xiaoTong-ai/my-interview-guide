import { useEffect } from 'react';
import { useLocation } from 'react-router-dom';
export function pageTitle(path: string): string {
  const routes: [RegExp, string][] = [
    [/^\/history\/\d+\/edit$/, '简历优化'],
    [/^\/login/, '登录'], [/^\/profile/, '个人资料'], [/^\/algorithms/, '算法练习'],
    [/^\/question-book/, '薄弱题本'], [/^\/interview-schedule/, '面试日程'],
    [/^\/knowledgebase\/chat/, '问答助手'], [/^\/knowledgebase-interview/, '知识库面试'],
    [/^\/knowledgebase/, '知识库'], [/^\/(history|upload)/, '简历管理'],
    [/^\/(interviews|voice-interview\/[^/]+\/(evaluation|recordings))/, '面试报告'],
    [/^\/(interview|voice-interview)/, '模拟面试'], [/^\/settings/, '设置'],
  ];
  return (routes.find(([pattern]) => pattern.test(path))?.[1] || '首页') + ' - InterviewGuide';
}
export default function RouteTitle() {
  const { pathname } = useLocation();
  useEffect(() => { document.title = pageTitle(pathname); }, [pathname]);
  return null;
}
