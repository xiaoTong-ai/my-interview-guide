# Executed by build_hot100.py.
add(46,'List<List<Integer>> permute(int[] nums)', '''List<List<Integer>>r=new ArrayList<>();go(nums,new boolean[nums.length],new ArrayList<>(),r);return r;}void go(int[]a,boolean[]v,List<Integer>p,List<List<Integer>>r){if(p.size()==a.length){r.add(new ArrayList<>(p));return;}for(int i=0;i<a.length;i++)if(!v[i]){v[i]=true;p.add(a[i]);go(a,v,p,r);p.remove(p.size()-1);v[i]=false;}''',
 '返回无重复整数数组的所有全排列，排列之间顺序不限，排列内部顺序有意义。', '回溯维护已使用位置，每次选择一个未使用元素。时间 O(n·n!)。',
 [([[1,2]],[[1,2],[2,1]]), ([[0]],[[0]]), ([[-1,0]], [[-1,0],[0,-1]])], 'UNORDERED')
add(78,'List<List<Integer>> subsets(int[] nums)', '''List<List<Integer>>r=new ArrayList<>();r.add(new ArrayList<>());for(int x:nums){int n=r.size();for(int i=0;i<n;i++){List<Integer>p=new ArrayList<>(r.get(i));p.add(x);r.add(p);}}return r;''',
 '返回无重复整数数组的所有子集，包含空集。子集内部与结果顺序均不限，不允许重复子集。', '每处理一个元素，将已有子集复制一份并加入该元素。时间 O(n·2^n)。',
 [([[1,2]],[[],[1],[2],[1,2]]), ([[0]],[[],[0]]), ([[]],[[]])], 'GROUPS')
add(17,'List<String> letterCombinations(String digits)', '''List<String>r=new ArrayList<>();if(digits.isEmpty())return r;r.add("");String[]m={"","","abc","def","ghi","jkl","mno","pqrs","tuv","wxyz"};for(char c:digits.toCharArray()){List<String>n=new ArrayList<>();for(String s:r)for(char x:m[c-'0'].toCharArray())n.add(s+x);r=n;}return r;''',
 '输入由 2 到 9 组成的数字字符串，返回电话键盘对应的所有字母组合，顺序不限。空输入返回空结果。', '逐位扩展已有前缀，或使用深度优先回溯。',
 [(['2'],['a','b','c']), ([''],[]), (['9'],['w','x','y','z'])], 'UNORDERED')
add(39,'List<List<Integer>> combinationSum(int[] candidates, int target)', '''Arrays.sort(candidates);List<List<Integer>>r=new ArrayList<>();dfs(candidates,target,0,new ArrayList<>(),r);return r;}void dfs(int[]a,int t,int start,List<Integer>p,List<List<Integer>>r){if(t==0){r.add(new ArrayList<>(p));return;}for(int i=start;i<a.length&&a[i]<=t;i++){p.add(a[i]);dfs(a,t-a[i],i,p,r);p.remove(p.size()-1);}''',
 '给定互异正整数 candidates 和正目标 target，列出和为目标的所有组合。每个候选数可重复使用，组合不重复，顺序不限。', '排序后回溯，递归仍从当前候选位置开始以允许复用。',
 [([[2,3,5],8],[[2,2,2,2],[2,3,3],[3,5]]), ([[4],3],[]), ([[2],4],[[2,2]])], 'GROUPS')
add(22,'List<String> generateParenthesis(int n)', '''List<String>r=new ArrayList<>();go("",n,n,r);return r;}void go(String s,int l,int r,List<String>a){if(l==0&&r==0){a.add(s);return;}if(l>0)go(s+"(",l-1,r,a);if(r>l)go(s+")",l,r-1,a);''',
 '生成由 n 对圆括号构成的所有合法字符串，1≤n≤8，顺序不限。', '剩余右括号多于左括号时才能添加右括号，确保所有前缀合法。',
 [([1],['()']), ([2],['(())','()()']), ([3],['((()))','(()())','(())()','()(())','()()()'])], 'UNORDERED')
add(79,'boolean exist(char[][] board, String word)', '''for(int i=0;i<board.length;i++)for(int j=0;j<board[0].length;j++)if(go(board,word,i,j,0))return true;return false;}boolean go(char[][]b,String w,int i,int j,int k){if(k==w.length())return true;if(i<0||j<0||i==b.length||j==b[0].length||b[i][j]!=w.charAt(k))return false;char c=b[i][j];b[i][j]=0;boolean ok=go(b,w,i-1,j,k+1)||go(b,w,i+1,j,k+1)||go(b,w,i,j-1,k+1)||go(b,w,i,j+1,k+1);b[i][j]=c;return ok;''',
 '在非空字符矩阵中判断能否沿四邻连接拼出非空 word，同一格在一次拼接中不能重复使用。', '从每格开始回溯，临时标记访问位置，返回时恢复。最坏 O(mn·3^L)。',
 [([[['A','B'],['C','D']],'ABD'],True), ([[['A','B']],'ABA'],False), ([[['a']],'a'],True)])
add(131,'List<List<String>> partition(String s)', '''List<List<String>>r=new ArrayList<>();go(s,0,new ArrayList<>(),r);return r;}void go(String s,int i,List<String>p,List<List<String>>r){if(i==s.length()){r.add(new ArrayList<>(p));return;}for(int j=i;j<s.length();j++){boolean ok=true;for(int l=i,h=j;l<h;l++,h--)if(s.charAt(l)!=s.charAt(h))ok=false;if(ok){p.add(s.substring(i,j+1));go(s,j+1,p,r);p.remove(p.size()-1);}}''',
 '将非空字符串划分成若干非空回文串，返回全部划分。划分之间顺序不限，每个划分中的片段必须保留原顺序。', '枚举当前片段终点，检查回文后递归处理剩余后缀。',
 [(['aab'],[['a','a','b'],['aa','b']]), (['a'],[['a']]), (['ab'],[['a','b']])], 'UNORDERED')
add(51,'List<List<String>> solveNQueens(int n)', '''List<List<String>>r=new ArrayList<>();go(n,0,new int[n],r);return r;}void go(int n,int row,int[]pos,List<List<String>>r){if(row==n){List<String>b=new ArrayList<>();for(int c:pos){char[]s=new char[n];Arrays.fill(s,'.');s[c]='Q';b.add(new String(s));}r.add(b);return;}for(int c=0;c<n;c++){boolean ok=true;for(int i=0;i<row;i++)if(pos[i]==c||Math.abs(pos[i]-c)==row-i)ok=false;if(ok){pos[row]=c;go(n,row+1,pos,r);}}''',
 '在 n×n 棋盘放 n 个皇后，任意两个不能同行同列或同对角线。1≤n≤9，返回全部不同棋盘，Q 为皇后，. 为空格，棋盘之间顺序不限。', '逐行选择列，检查之前各行是否发生列或对角线冲突。',
 [([1],[['Q']]), ([2],[]), ([4],[['.Q..','...Q','Q...','..Q.'],['..Q.','Q...','...Q','.Q..']])], 'UNORDERED')
add(35,'int searchInsert(int[] nums, int target)', '''int l=0,r=nums.length;while(l<r){int m=(l+r)>>>1;if(nums[m]<target)l=m+1;else r=m;}return l;''',
 '在严格递增数组中查找 target，存在时返回下标，否则返回保持有序所需的插入位置。要求 O(log n)。', '二分求第一个大于等于目标的位置。',
 [([[1,4,7],5],2), ([[1],0],0), ([[1,3],4],2)])
add(34,'int[] searchRange(int[] nums, int target)', '''return new int[]{bound(nums,target,false),bound(nums,target,true)};}int bound(int[]a,int t,boolean last){int l=0,r=a.length;while(l<r){int m=(l+r)>>>1;if(a[m]<t||(last&&a[m]==t))l=m+1;else r=m;}int i=last?l-1:l;return i>=0&&i<a.length&&a[i]==t?i:-1;''',
 '在非递减数组中返回 target 的首尾下标，不存在时为 [-1,-1]。允许空数组，时间 O(log n)。', '分别二分寻找左边界与右边界。',
 [([[1,2,2,2,4],2],[1,3]), ([[],1],[-1,-1]), ([[1],1],[0,0])])
add(33,'int search(int[] nums, int target)', '''int l=0,r=nums.length-1;while(l<=r){int m=(l+r)>>>1;if(nums[m]==target)return m;if(nums[l]<=nums[m]){if(nums[l]<=target&&target<nums[m])r=m-1;else l=m+1;}else{if(nums[m]<target&&target<=nums[r])l=m+1;else r=m-1;}}return -1;''',
 '互异递增数组经过一次循环旋转。返回 target 的下标，不存在返回 -1。要求 O(log n)。', '每轮至少一半有序，据目标是否在该段范围决定搜索方向。',
 [([[4,5,1,2,3],2],3), ([[1],0],-1), ([[1,2,3],1],0)])
add(153,'int findMin(int[] nums)', '''int l=0,r=nums.length-1;while(l<r){int m=(l+r)>>>1;if(nums[m]>nums[r])l=m+1;else r=m;}return nums[l];''',
 '非空互异递增数组经过循环旋转，返回最小值。要求 O(log n)。', '中点大于右端说明最小值在右半，否则在包含中点的左半。',
 [([[4,5,1,2,3]],1), ([[2]],2), ([[1,2,3]],1)])
add(4,'double findMedianSortedArrays(int[] nums1, int[] nums2)', '''if(nums1.length>nums2.length)return findMedianSortedArrays(nums2,nums1);int m=nums1.length,n=nums2.length,l=0,r=m;while(l<=r){int i=(l+r)/2,j=(m+n+1)/2-i;long a=i==0?Long.MIN_VALUE:nums1[i-1],b=i==m?Long.MAX_VALUE:nums1[i],c=j==0?Long.MIN_VALUE:nums2[j-1],d=j==n?Long.MAX_VALUE:nums2[j];if(a<=d&&c<=b)return (m+n)%2==1?Math.max(a,c):((double)Math.max(a,c)+Math.min(b,d))/2;if(a>d)r=i-1;else l=i+1;}return 0;''',
 '求两个非递减数组合并后的中位数，至少一个非空。要求 O(log(m+n))，不能只取整。', '在较短数组上二分分割点，保证两边数量与大小关系均正确。',
 [([[1,3],[2]],2.0), ([[],[2,4]],3.0), ([[2147483647],[2147483647]],2147483647.0)])
add(20,'boolean isValid(String s)', '''Deque<Character>d=new ArrayDeque<>();for(char c:s.toCharArray()){if(c=='('||c=='['||c=='{')d.push(c);else{if(d.isEmpty())return false;char p=d.pop();if(c==')'&&p!='('||c==']'&&p!='['||c=='}'&&p!='{')return false;}}return d.isEmpty();''',
 '输入仅含 ()[]{}，判断括号是否按正确类型和嵌套次序闭合。', '栈保存未闭合左括号，右括号必须匹配栈顶。时间 O(n)。',
 [(['([]){}'],True), (['([)]'],False), ([']'],False)])
add(155,'''class MinStack {
  public MinStack() { }
  public void push(int val) { }
  public void pop() { }
  public int top() { return 0; }
  public int getMin() { return 0; }
}''', '''class MinStack {
 Deque<int[]>s=new ArrayDeque<>();
 public MinStack(){}
 public void push(int val){s.push(new int[]{val,s.isEmpty()?val:Math.min(val,s.peek()[1])});}
 public void pop(){s.pop();}
 public int top(){return s.peek()[0];}
 public int getMin(){return s.peek()[1];}
}''',
 '实现支持 push、pop、top、getMin 的栈，每种操作均为 O(1)。保证读取与弹出时非空。输入 [操作数组,参数数组]，首项为构造器，void 输出 null。',
 '每个栈项同时保存该值与入栈时的历史最小值。',
 [([['MinStack','push','push','getMin','pop','top'],[[],[3],[-2],[],[],[]]],[None,None,None,-2,None,3]),
  ([['MinStack','push','push','pop','getMin'],[[],[1],[1],[],[]]],[None,None,None,None,1]),
  ([['MinStack','push','top'],[[],[-2147483648],[]]],[None,None,-2147483648])])
add(394,'String decodeString(String s)', '''Deque<Integer>counts=new ArrayDeque<>();Deque<StringBuilder>stack=new ArrayDeque<>();StringBuilder cur=new StringBuilder();int k=0;for(char c:s.toCharArray()){if(Character.isDigit(c))k=k*10+c-'0';else if(c=='['){counts.push(k);stack.push(cur);cur=new StringBuilder();k=0;}else if(c==']'){String part=cur.toString();cur=stack.pop();cur.append(part.repeat(counts.pop()));}else cur.append(c);}return cur.toString();''',
 '展开合法编码串：k[片段] 表示重复 k 次，允许嵌套，数字仅作为重复次数。输出长度保证有限。', '栈保存外层文本与重复次数，闭括号时完成一层展开。',
 [(['2[a3[b]]'],'abbbabbb'), (['10[x]'],'xxxxxxxxxx'), (['abc'],'abc')])
add(739,'int[] dailyTemperatures(int[] temperatures)', '''int[]r=new int[temperatures.length];Deque<Integer>s=new ArrayDeque<>();for(int i=0;i<temperatures.length;i++){while(!s.isEmpty()&&temperatures[i]>temperatures[s.peek()]){int j=s.pop();r[j]=i-j;}s.push(i);}return r;''',
 '对每天返回还要等几天才能遇到严格更高温度，之后不存在时为 0。', '单调栈保存等待更高温度的位置，新温度为所有较低栈顶结算答案。时间 O(n)。',
 [([[30,40,40,50]],[1,2,1,0]), ([[50,40]],[0,0]), ([[30]],[0])])
add(84,'int largestRectangleArea(int[] heights)', '''Deque<Integer>s=new ArrayDeque<>();int best=0;for(int i=0;i<=heights.length;i++){int h=i==heights.length?0:heights[i];while(!s.isEmpty()&&heights[s.peek()]>h){int x=s.pop(),l=s.isEmpty()?-1:s.peek();best=Math.max(best,heights[x]*(i-l-1));}s.push(i);}return best;''',
 '单位宽度柱状图给出非负高度，返回完全位于柱形内的最大矩形面积。', '递增单调栈在遇到较矮柱子时确定被弹出高度的最大宽度。时间 O(n)。',
 [([[2,1,4,5,1]],8), ([[0,0]],0), ([[2,2]],4)])
add(215,'int findKthLargest(int[] nums, int k)', '''PriorityQueue<Integer>q=new PriorityQueue<>();for(int x:nums){q.add(x);if(q.size()>k)q.poll();}return q.peek();''',
 '返回数组按降序排列后的第 k 个元素，重复值分别计数，k 合法。', '维护大小为 k 的最小堆，堆顶即第 k 大。时间 O(n log k)。',
 [([[3,1,3,2],2],3), ([[-3,-1],2],-3), ([[7],1],7)])
add(347,'int[] topKFrequent(int[] nums, int k)', '''Map<Integer,Integer>m=new HashMap<>();for(int x:nums)m.merge(x,1,Integer::sum);PriorityQueue<Integer>q=new PriorityQueue<>((a,b)->Integer.compare(m.get(a),m.get(b)));for(int x:m.keySet()){q.add(x);if(q.size()>k)q.poll();}int[]r=new int[k];for(int i=0;i<k;i++)r[i]=q.poll();return r;''',
 '返回出现频率最高的 k 个不同元素，顺序不限。保证前 k 名集合唯一，k 合法。', '哈希表计数，再用大小为 k 的最小堆筛选。时间 O(n log k)。',
 [([[1,1,1,2,2,3],2],[1,2]), ([[0],1],[0]), ([[-1,-1,2],1],[-1])], 'UNORDERED')
add(295,'''class MedianFinder {
  public MedianFinder() { }
  public void addNum(int num) { }
  public double findMedian() { return 0; }
}''', '''class MedianFinder {
 PriorityQueue<Integer>lo=new PriorityQueue<>(Comparator.reverseOrder()),hi=new PriorityQueue<>();
 public MedianFinder(){}
 public void addNum(int num){lo.add(num);hi.add(lo.poll());if(hi.size()>lo.size())lo.add(hi.poll());}
 public double findMedian(){return lo.size()>hi.size()?lo.peek():((double)lo.peek()+hi.peek())/2;}
}''',
 '数据流支持 addNum 和 findMedian。查询时保证已有数据，偶数个元素取中间两个数的平均值。输入 [操作数组,参数数组]，首项为构造器，void 输出 null。',
 '大顶堆存较小一半，小顶堆存较大一半，维持大小差不超过一。插入 O(log n)，查询 O(1)。',
 [([['MedianFinder','addNum','addNum','findMedian','addNum','findMedian'],[[],[1],[4],[],[2],[]]],[None,None,None,2.5,None,2.0]),
  ([['MedianFinder','addNum','findMedian'],[[],[-2],[]]],[None,None,-2.0]),
  ([['MedianFinder','addNum','addNum','findMedian'],[[],[2147483647],[2147483647],[]]],[None,None,None,2147483647.0])])
add(121,'int maxProfit(int[] prices)', '''int min=Integer.MAX_VALUE,b=0;for(int p:prices){min=Math.min(min,p);b=Math.max(b,p-min);}return b;''',
 '只能先买入一次再在之后卖出一次，求最大收益。可以不交易，此时收益为 0。', '遍历维护历史最低价格和最佳价差。时间 O(n)。',
 [([[6,2,5,1,7]],6), ([[5,4,3]],0), ([[1]],0)])
add(55,'boolean canJump(int[] nums)', '''int reach=0;for(int i=0;i<nums.length;i++){if(i>reach)return false;reach=Math.max(reach,i+nums[i]);}return true;''',
 '从非空数组首位出发，每个非负数表示该位置允许的最大向前跳跃距离，判断能否到达末位。', '维护已可达范围的最远位置，遇到范围外下标则失败。时间 O(n)。',
 [([[2,0,1]],True), ([[1,0,1]],False), ([[0]],True)])
add(45,'int jump(int[] nums)', '''int steps=0,end=0,far=0;for(int i=0;i<nums.length-1;i++){far=Math.max(far,i+nums[i]);if(i==end){steps++;end=far;}}return steps;''',
 '跳跃规则同跳跃游戏，保证末位可达，求到达末位的最少跳跃次数。', '将当前可达范围视为 BFS 一层，走到层边界时更新最远下一层。时间 O(n)。',
 [([[2,3,1,1,4]],2), ([[0]],0), ([[1,1,1]],2)])
add(763,'List<Integer> partitionLabels(String s)', '''int[]last=new int[26];for(int i=0;i<s.length();i++)last[s.charAt(i)-'a']=i;List<Integer>r=new ArrayList<>();int start=0,end=0;for(int i=0;i<s.length();i++){end=Math.max(end,last[s.charAt(i)-'a']);if(i==end){r.add(i-start+1);start=i+1;}}return r;''',
 '把小写字符串切为尽可能多的连续片段，使同一个字母只出现在一个片段中，返回各段长度。', '片段终点必须覆盖其中所有字母的最后出现位置。时间 O(n)。',
 [(['abaccd'],[3,2,1]), (['aaaa'],[4]), (['abc'],[1,1,1])])
add(70,'int climbStairs(int n)', '''int a=1,b=1;for(int i=2;i<=n;i++){int t=a+b;a=b;b=t;}return b;''',
 '每次可上 1 或 2 级台阶，求到达第 n 级的方法数，1≤n≤45。', '最后一步来自 n-1 或 n-2，滚动保存两个状态。时间 O(n)。',
 [([1],1), ([4],5), ([10],89)])
add(118,'List<List<Integer>> generate(int numRows)', '''List<List<Integer>>r=new ArrayList<>();for(int i=0;i<numRows;i++){List<Integer>a=new ArrayList<>();for(int j=0;j<=i;j++)a.add(j==0||j==i?1:r.get(i-1).get(j-1)+r.get(i-1).get(j));r.add(a);}return r;''',
 '返回杨辉三角前 numRows 行，1≤numRows≤30，两边为 1，内部为上方相邻两个数之和。', '逐行构造，上一行提供转移。时间 O(n²)。',
 [([1],[[1]]), ([3],[[1],[1,1],[1,2,1]]), ([4],[[1],[1,1],[1,2,1],[1,3,3,1]])])
add(198,'int rob(int[] nums)', '''int a=0,b=0;for(int x:nums){int t=Math.max(b,a+x);a=b;b=t;}return b;''',
 '一排房屋各存非负金额，不能选择相邻房屋，求可取得的最大总金额。', '每个位置比较跳过与选取两种状态，滚动数组。时间 O(n)，空间 O(1)。',
 [([[2,7,3,9]],16), ([[2,1,1,2]],4), ([[0]],0)])
add(279,'int numSquares(int n)', '''int[]d=new int[n+1];Arrays.fill(d,n+1);d[0]=0;for(int i=1;i<=n;i++)for(int j=1;j*j<=i;j++)d[i]=Math.min(d[i],d[i-j*j]+1);return d[n];''',
 '求正整数 n 最少能写成几个完全平方数之和，平方数允许重复。', '完全背包动态规划，枚举最后使用的平方数。时间 O(n√n)。',
 [([12],3), ([13],2), ([1],1)])
add(322,'int coinChange(int[] coins, int amount)', '''int[]d=new int[amount+1];Arrays.fill(d,amount+1);d[0]=0;for(int i=1;i<=amount;i++)for(int c:coins)if(c<=i)d[i]=Math.min(d[i],d[i-c]+1);return d[amount]>amount?-1:d[amount];''',
 '正整数硬币面额可无限使用，求凑出非负 amount 的最少枚数，无解返回 -1。', '动态规划枚举最后一枚硬币，零金额需要零枚。时间 O(amount·面额数)。',
 [([[1,3,4],6],2), ([[2],3],-1), ([[2],0],0)])
add(139,'boolean wordBreak(String s, List<String> wordDict)', '''Set<String>w=new HashSet<>(wordDict);boolean[]d=new boolean[s.length()+1];d[0]=true;for(int i=1;i<=s.length();i++)for(int j=0;j<i;j++)if(d[j]&&w.contains(s.substring(j,i))){d[i]=true;break;}return d[s.length()];''',
 '判断字符串是否可拼接为词典中一个或多个单词，词典单词可重复使用。', 'dp[i] 表示前 i 个字符可拆分，尝试最后一个单词的起点。',
 [(['applepenapple',['apple','pen']],True), (['catsandog',['cat','cats','sand','dog']],False), (['a',['a']],True)])
add(300,'int lengthOfLIS(int[] nums)', '''int[]tail=new int[nums.length];int size=0;for(int x:nums){int l=0,r=size;while(l<r){int m=(l+r)/2;if(tail[m]<x)l=m+1;else r=m;}tail[l]=x;if(l==size)size++;}return size;''',
 '求最长严格递增子序列长度，所选元素不必连续，相等元素不能递增。', '维护每种长度的最小尾值，用二分定位替换。时间 O(n log n)。',
 [([[3,1,2,5,4]],3), ([[2,2,2]],1), ([[-2,-1,0]],3)])
add(152,'int maxProduct(int[] nums)', '''int hi=nums[0],lo=hi,b=hi;for(int i=1;i<nums.length;i++){int x=nums[i],a=hi*x,c=lo*x;hi=Math.max(x,Math.max(a,c));lo=Math.min(x,Math.min(a,c));b=Math.max(b,hi);}return b;''',
 '求非空整数数组中非空连续子数组的最大乘积。所有连续子数组乘积保证在 int 范围内。', '同时维护最大最小结尾乘积，负数可将最小值翻为最大值。时间 O(n)。',
 [([[-2,3,-4]],24), ([[-2,0,-1]],0), ([[-2]],-2)])
add(416,'boolean canPartition(int[] nums)', '''int sum=0;for(int x:nums)sum+=x;if(sum%2!=0)return false;boolean[]d=new boolean[sum/2+1];d[0]=true;for(int x:nums)for(int j=sum/2;j>=x;j--)d[j]|=d[j-x];return d[sum/2];''',
 '判断正整数数组能否分成两组，使两组总和相同，每个元素恰好使用一次。', '总和必须为偶数，再进行目标为一半总和的 0/1 背包。逆序转移避免重复使用。',
 [([[1,5,11,5]],True), ([[1,2,5]],False), ([[1,2]],False)])
add(32,'int longestValidParentheses(String s)', '''Deque<Integer>st=new ArrayDeque<>();st.push(-1);int b=0;for(int i=0;i<s.length();i++){if(s.charAt(i)=='(')st.push(i);else{st.pop();if(st.isEmpty())st.push(i);else b=Math.max(b,i-st.peek());}}return b;''',
 '输入仅含圆括号，返回最长连续合法括号片段的长度。', '栈保存未匹配左括号位置及最后一个不可用边界。时间 O(n)。',
 [([')()())'],4), ([''],0), (['(()'],2)])
add(62,'int uniquePaths(int m, int n)', '''int[]d=new int[n];Arrays.fill(d,1);for(int i=1;i<m;i++)for(int j=1;j<n;j++)d[j]+=d[j-1];return d[n-1];''',
 '在 m×n 网格从左上到右下，每步只向右或向下，计算路径数量。m,n≥1，答案保证在 int 范围内。', '每格路径数为上方与左方之和，用一维数组压缩。时间 O(mn)。',
 [([3,4],10), ([1,5],1), ([2,2],2)])
add(64,'int minPathSum(int[][] grid)', '''int n=grid[0].length;int[]d=new int[n];Arrays.fill(d,Integer.MAX_VALUE);d[0]=0;for(int[]row:grid)for(int j=0;j<n;j++)d[j]=(j==0?d[j]:Math.min(d[j],d[j-1]))+row[j];return d[n-1];''',
 '非空非负矩阵中从左上走到右下，每步向右或向下，求经过格子数值总和的最小值。', '每格从上方或左方的较小路径转移，滚动数组。时间 O(mn)。',
 [([[[1,3,1],[1,5,1],[4,2,1]]],7), ([[[0]]],0), ([[[1,2,3]]],6)])
add(5,'String longestPalindrome(String s)', '''int start=0,best=0;for(int c=0;c<s.length();c++)for(int k=0;k<2;k++){int l=c,r=c+k;while(l>=0&&r<s.length()&&s.charAt(l)==s.charAt(r)){if(r-l+1>best){start=l;best=r-l+1;}l--;r++;}}return s.substring(start,start+best);''',
 '返回非空字符串中最长的连续回文片段，多解时任意一个都可。', '分别枚举奇数和偶数长度的中心，向两边扩展。时间 O(n²)，空间 O(1)。',
 [(['babad'],'bab'), (['cbbd'],'bb'), (['a'],'a')], 'PALINDROME')
add(1143,'int longestCommonSubsequence(String text1, String text2)', '''int[]d=new int[text2.length()+1];for(int i=1;i<=text1.length();i++){int diag=0;for(int j=1;j<=text2.length();j++){int old=d[j];d[j]=text1.charAt(i-1)==text2.charAt(j-1)?diag+1:Math.max(d[j],d[j-1]);diag=old;}}return d[text2.length()];''',
 '返回两个字符串的最长公共子序列长度，子序列保留相对次序但不要求连续。', '末尾相同则接在对角状态后，否则取删去任一末尾的较大值。时间 O(mn)。',
 [(['abcde','ace'],3), (['abc','xyz'],0), (['aa','a'],1)])
add(72,'int minDistance(String word1, String word2)', '''int[]d=new int[word2.length()+1];for(int j=0;j<d.length;j++)d[j]=j;for(int i=1;i<=word1.length();i++){int diag=d[0];d[0]=i;for(int j=1;j<d.length;j++){int old=d[j];d[j]=word1.charAt(i-1)==word2.charAt(j-1)?diag:1+Math.min(diag,Math.min(d[j],d[j-1]));diag=old;}}return d[word2.length()];''',
 '每步可插入、删除或替换一个字符，求把 word1 变成 word2 的最少步骤，允许空串。', '前缀动态规划比较三种编辑操作，滚动保存上一行与对角值。时间 O(mn)。',
 [(['horse','ros'],3), (['','abc'],3), (['same','same'],0)])
add(136,'int singleNumber(int[] nums)', '''int r=0;for(int x:nums)r^=x;return r;''',
 '非空数组中一个元素只出现一次，其余每个元素恰出现两次，找出单独元素。要求线性时间、常量额外空间。', '异或满足交换律，成对相同元素抵消。',
 [([[2,1,2]],1), ([[-1,3,3]],-1), ([[0]],0)])
add(169,'int majorityElement(int[] nums)', '''int v=0,c=0;for(int x:nums){if(c==0)v=x;c+=x==v?1:-1;}return v;''',
 '非空数组保证有一个值出现次数严格超过一半，返回该值。', 'Boyer–Moore 投票法将不同元素成对抵消。时间 O(n)，空间 O(1)。',
 [([[3,2,3]],3), ([[1]],1), ([[2,2,1,1,2]],2)])
add(75,'void sortColors(int[] nums)', '''int l=0,i=0,r=nums.length-1;while(i<=r){if(nums[i]==0){int t=nums[l];nums[l++]=nums[i];nums[i++]=t;}else if(nums[i]==2){int t=nums[r];nums[r--]=nums[i];nums[i]=t;}else i++;}''',
 '数组只含 0、1、2，原地排列成所有 0 在前、1 居中、2 在后。不可调用排序库。', '荷兰国旗三指针，维护已处理的零区、一块与二区。时间 O(n)，空间 O(1)。',
 [([[2,0,1,2,0]],[0,0,1,2,2]), ([[1]],[1]), ([[2,2,0]],[0,2,2])])
add(31,'void nextPermutation(int[] nums)', '''int i=nums.length-2;while(i>=0&&nums[i]>=nums[i+1])i--;if(i>=0){int j=nums.length-1;while(nums[j]<=nums[i])j--;int t=nums[i];nums[i]=nums[j];nums[j]=t;}for(int l=i+1,r=nums.length-1;l<r;l++,r--){int t=nums[l];nums[l]=nums[r];nums[r]=t;}''',
 '将整数数组原地改为字典序紧邻的下一排列。已为最大排列时改为最小排列，允许重复值。', '从右寻找首个上升位置，与右侧刚好更大的值交换，再反转递减后缀。时间 O(n)。',
 [([[1,3,2]],[2,1,3]), ([[3,2,1]],[1,2,3]), ([[1,1,5]],[1,5,1])])
add(287,'int findDuplicate(int[] nums)', '''int s=nums[0],f=nums[nums[0]];while(s!=f){s=nums[s];f=nums[nums[f]];}s=0;while(s!=f){s=nums[s];f=nums[f];}return s;''',
 '长度 n+1 的数组每个值在 1..n，仅一个数重复但可重复多次。不可修改数组，使用常量额外空间，返回重复数。', '将值视为下一下标，重复数对应功能图的环入口，用快慢指针定位。时间 O(n)。',
 [([[1,3,4,2,2]],2), ([[3,1,3,4,2]],3), ([[2,2,2,2,2]],2)])
