import { Link } from 'react-router-dom';
import { ROUTES } from '../constants/routes';
export default function LearningMaterialsEmpty() {
  return <div role="status" className="my-3 rounded-xl border border-slate-200 bg-slate-50 p-4 text-sm dark:border-slate-700 dark:bg-slate-800">
    <p>还没有个人知识库。上传学习资料后，即可检索与本题相关的内容。</p>
    <div className="mt-3 flex flex-wrap gap-4"><Link className="text-primary-600" to={ROUTES.knowledgebaseUpload}>上传学习资料</Link><Link className="text-primary-600" to={ROUTES.knowledgebase}>前往知识库</Link></div>
  </div>;
}
