import { useEffect, useState } from 'react';
import { interviewApi } from '../api/interview';
import { voiceInterviewApi } from '../api/voiceInterview';
import { skillApi } from '../api/skill';
import { historyApi } from '../api/history';
import { practiceApi } from '../api/practice';
import { buildHomeSessions } from '../utils/homeOverview';
import type { HomeSession } from '../types/home';

export function useHomeOverview() {
  const [sessions, setSessions] = useState<HomeSession[]>([]);
  const [resumeCount, setResumeCount] = useState<number | null>(null);
  const [questionCount, setQuestionCount] = useState<number | null>(null);
  const [loading, setLoading] = useState(true);
  const [failed, setFailed] = useState<string[]>([]);
  const [revision, setRevision] = useState(0);
  useEffect(() => {
    let active = true;
    setLoading(true);
    void Promise.allSettled([
      interviewApi.listSessions(), voiceInterviewApi.getAllSessions(), skillApi.listSkills(),
      historyApi.getResumes(), practiceApi.list({ page: 0, mastery: 'TODO' }),
    ]).then(([text, voice, skills, resumes, questions]) => {
      if (!active) return;
      setSessions(buildHomeSessions(text.status === 'fulfilled' ? text.value : [],
        voice.status === 'fulfilled' ? voice.value : [], skills.status === 'fulfilled' ? skills.value : []));
      setResumeCount(resumes.status === 'fulfilled' ? resumes.value.length : null);
      setQuestionCount(questions.status === 'fulfilled' ? questions.value.total : null);
      const results = [text, voice, skills, resumes, questions];
      const labels = ['文字面试记录', '语音面试记录', '岗位方向', '简历', '薄弱题本'];
      setFailed(results.flatMap((result, i) => result.status === 'rejected' ? [labels[i]] : []));
      setLoading(false);
    });
    return () => { active = false; };
  }, [revision]);
  return { sessions, resumeCount, questionCount, loading, failed, retry: () => setRevision(value => value + 1) };
}
