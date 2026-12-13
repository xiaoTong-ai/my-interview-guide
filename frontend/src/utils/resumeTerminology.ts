export function isTerminologyAdvice(text: string): boolean {
  return /(统一|规范|纠正|修正).*(命名|名称|术语|大小写|拼写)|(术语|大小写|拼写).*(统一|规范|错误|不一致)/.test(text);
}
export function normalizeTerminology(text: string): string {
  const terms: [string,string][] = [['mybatis[\\s-]*plus','MyBatis-Plus'],['spring[\\s-]*boot','Spring Boot'],['spring[\\s-]*mvc','Spring MVC'],['mybatis','MyBatis'],['mysql','MySQL'],['nacos','Nacos'],['elastic[\\s-]*search','Elasticsearch'],['github','GitHub'],['xxl?[\\s-]*job','XXL-JOB'],['openmv','OpenMV'],['stm32f4','STM32F4'],['rabbitmq','RabbitMQ'],['zookeeper','Zookeeper'],['redis','Redis'],['kafka','Kafka'],['docker','Docker'],['nginx','Nginx'],['minio','MinIO'],['java','Java'],['mooc','MOOC'],['sdk','SDK'],['api','API'],['jar','JAR'],['markdown','Markdown'],['spring','Spring'],['ddd','DDD'],['ioc','IoC'],['aop','AOP']];
  return terms.reduce((value,[pattern,name])=>value.replace(new RegExp(`(?<![A-Za-z0-9_])${pattern}(?![A-Za-z0-9_])`,'gi'),()=>name),text);
}
