CREATE TABLE algorithm_problems (
  id VARCHAR(255) PRIMARY KEY,
  owner_id VARCHAR(255),
  published BOOLEAN NOT NULL DEFAULT FALSE,
  version INTEGER NOT NULL DEFAULT 0,
  title VARCHAR(255),
  difficulty VARCHAR(255),
  tags TEXT,
  description TEXT,
  starter TEXT,
  samples_json TEXT,
  tests_json TEXT,
  reference_code TEXT,
  explanation TEXT,
  source TEXT,
  license VARCHAR(255),
  created_at TIMESTAMP WITH TIME ZONE
);
CREATE TABLE algorithm_submissions (
  language VARCHAR(20) NOT NULL DEFAULT 'JAVA25',
  id VARCHAR(255) PRIMARY KEY,
  owner_id VARCHAR(255),
  request_id VARCHAR(255),
  problem_id VARCHAR(255),
  problem_version INTEGER NOT NULL DEFAULT 0,
  code TEXT,
  mode VARCHAR(255),
  input TEXT,
  status VARCHAR(255),
  passed INTEGER NOT NULL DEFAULT 0,
  total INTEGER NOT NULL DEFAULT 0,
  output TEXT,
  diagnostic TEXT,
  created_at TIMESTAMP WITH TIME ZONE,
  lease_until TIMESTAMP WITH TIME ZONE,
  token VARCHAR(255)
);
CREATE TABLE algorithm_progress (
  id VARCHAR(255) PRIMARY KEY,
  owner_id VARCHAR(255),
  problem_id VARCHAR(255),
  draft TEXT,
  revision BIGINT NOT NULL DEFAULT 0,
  favorite BOOLEAN NOT NULL DEFAULT FALSE,
  weak BOOLEAN NOT NULL DEFAULT FALSE,
  mastery VARCHAR(255),
  updated_at TIMESTAMP WITH TIME ZONE
);
CREATE UNIQUE INDEX uq_algorithm_request ON algorithm_submissions(owner_id, request_id);
CREATE UNIQUE INDEX uq_algorithm_progress ON algorithm_progress(owner_id, problem_id);
CREATE INDEX idx_algorithm_queue ON algorithm_submissions(status, created_at);
CREATE INDEX idx_algorithm_history ON algorithm_submissions(owner_id, problem_id, created_at);
INSERT INTO algorithm_problems (id,version,title,difficulty,tags,description,starter,samples_json,tests_json,reference_code,explanation,source,license,published,created_at) VALUES ('sum-sequence',1,'序列求和','EASY','数组,遍历','输入 n（0≤n≤1000），之后输入 n 个整数（绝对值≤1000000），输出所有整数之和。','import java.util.*;
public class Main {
  public static void main(String[] args) {
    Scanner s = new Scanner(System.in);
    // 从标准输入读取，向标准输出打印答案
  }
}
','[{"input": "3\n1 2 3\n", "output": "6\n"}]','[{"input": "3\n1 2 3\n", "output": "6\n"}, {"input": "0\n", "output": "0\n"}, {"input": "4\n-1 2 -3 4\n", "output": "2\n"}]','import java.util.*; public class Main { public static void main(String[] args) {Scanner s=new Scanner(System.in); int n=s.nextInt(); long sum=0; for(int i=0;i<n;i++) sum+=s.nextLong(); System.out.println(sum); }}','留意空序列、负数以及边界条件，结合题目标签分析复杂度。','项目原创','Apache-2.0',TRUE,CURRENT_TIMESTAMP);
INSERT INTO algorithm_problems (id,version,title,difficulty,tags,description,starter,samples_json,tests_json,reference_code,explanation,source,license,published,created_at) VALUES ('distinct-count',1,'不同元素个数','EASY','哈希表,集合','输入 n（0≤n≤1000）和 n 个整数，输出不同整数的个数。','import java.util.*;
public class Main {
  public static void main(String[] args) {
    Scanner s = new Scanner(System.in);
    // 从标准输入读取，向标准输出打印答案
  }
}
','[{"input": "5\n1 2 2 3 1\n", "output": "3\n"}]','[{"input": "5\n1 2 2 3 1\n", "output": "3\n"}, {"input": "0\n", "output": "0\n"}, {"input": "3\n-1 -1 -1\n", "output": "1\n"}]','import java.util.*; public class Main { public static void main(String[] args) {Scanner s=new Scanner(System.in); int n=s.nextInt(); Set<Integer> set=new HashSet<>(); for(int i=0;i<n;i++)set.add(s.nextInt()); System.out.println(set.size()); }}','留意空序列、负数以及边界条件，结合题目标签分析复杂度。','项目原创','Apache-2.0',TRUE,CURRENT_TIMESTAMP);
INSERT INTO algorithm_problems (id,version,title,difficulty,tags,description,starter,samples_json,tests_json,reference_code,explanation,source,license,published,created_at) VALUES ('max-window',1,'定长窗口最大和','MEDIUM','滑动窗口,数组','输入 n 和 k（1≤k≤n≤1000），之后输入 n 个整数（绝对值≤1000000）。输出长度恰好为 k 的连续子数组的最大和。','import java.util.*;
public class Main {
  public static void main(String[] args) {
    Scanner s = new Scanner(System.in);
    // 从标准输入读取，向标准输出打印答案
  }
}
','[{"input": "5 2\n1 4 -2 3 5\n", "output": "8\n"}]','[{"input": "5 2\n1 4 -2 3 5\n", "output": "8\n"}, {"input": "3 1\n-5 -2 -7\n", "output": "-2\n"}, {"input": "3 3\n1 2 3\n", "output": "6\n"}]','import java.util.*; public class Main { public static void main(String[] args) {Scanner s=new Scanner(System.in); int n=s.nextInt(); int k=s.nextInt();long[] a=new long[n];long sum=0,best=Long.MIN_VALUE;for(int i=0;i<n;i++){a[i]=s.nextLong();sum+=a[i];if(i>=k)sum-=a[i-k];if(i>=k-1)best=Math.max(best,sum);}System.out.println(best); }}','留意空序列、负数以及边界条件，结合题目标签分析复杂度。','项目原创','Apache-2.0',TRUE,CURRENT_TIMESTAMP);
