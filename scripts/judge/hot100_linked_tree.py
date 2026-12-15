# Executed by build_hot100.py; locally authored implementations and fixtures.
add(160,'ListNode getIntersectionNode(ListNode headA, ListNode headB)', '''ListNode a=headA,b=headB;while(a!=b){a=a==null?headB:a.next;b=b==null?headA:b.next;}return a;''',
 '寻找两个无环链表共享的第一个节点，不能按数值相等判断。输入为 [独有前缀A,独有前缀B,共享后缀]，输出交点在 A 中的下标，无交点返回 -1。', '双指针走完各自链表后转到另一条链，抵消长度差。时间 O(m+n)。',
 [([[1,2],[9],[3,4]],2), ([[1],[1],[]],-1), ([[],[],[5]],0)],
 driver='ListNode shared=list(a.get(2)),x=attach(list(a.get(0)),shared),y=attach(list(a.get(1)),shared); ListNode z=new Solution().getIntersectionNode(x,y); return index(x,z);')
add(206,'ListNode reverseList(ListNode head)', '''ListNode p=null;while(head!=null){ListNode n=head.next;head.next=p;p=head;head=n;}return p;''',
 '将无环单链表反转，返回新的头节点。允许空链表。', '逐个节点反向连接，维护前驱和未处理部分。时间 O(n)，空间 O(1)。',
 [([[1,3,5]],[5,3,1]), ([[]],[]), ([[8]],[8])])
add(234,'boolean isPalindrome(ListNode head)', '''List<Integer>a=new ArrayList<>();for(;head!=null;head=head.next)a.add(head.val);for(int l=0,r=a.size()-1;l<r;l++,r--)if(!a.get(l).equals(a.get(r)))return false;return true;''',
 '判断单链表的数值序列是否回文。链表非空。', '参考解收集数值后双指针比较，时间 O(n)、空间 O(n)。进阶可反转后半链表实现 O(1) 空间。',
 [([[1,2,1]],True), ([[1,2]],False), ([[7]],True)])
for number in [141,142]:
 add(number,('boolean hasCycle(ListNode head)' if number==141 else 'ListNode detectCycle(ListNode head)'),
     ('''ListNode s=head,f=head;while(f!=null&&f.next!=null){s=s.next;f=f.next.next;if(s==f)return true;}return false;''' if number==141 else '''ListNode s=head,f=head;while(f!=null&&f.next!=null){s=s.next;f=f.next.next;if(s==f){s=head;while(s!=f){s=s.next;f=f.next;}return s;}}return null;'''),
     '输入 [节点值数组,pos]，pos 为尾节点指向的下标，-1 表示无环。'+('判断是否存在环。' if number==141 else '返回环入口节点；输出其原始下标，无环为 -1。'),
     '快慢指针检测相遇。找入口时将一指针移回头节点，两者同步前进。时间 O(n)，空间 O(1)。',
     [([[1,2,3],1],True if number==141 else 1), ([[1],-1],False if number==141 else -1), ([[4],0],True if number==141 else 0)],
     driver='ListNode h=list(a.get(0)); List<ListNode> nodes=new ArrayList<>();for(ListNode n=h;n!=null;n=n.next)nodes.add(n);int p=num(a.get(1));if(p>=0)nodes.get(nodes.size()-1).next=nodes.get(p);'+('return new Solution().hasCycle(h);' if number==141 else 'ListNode z=new Solution().detectCycle(h);return z==null?-1:nodes.indexOf(z);'))
add(21,'ListNode mergeTwoLists(ListNode list1, ListNode list2)', '''ListNode d=new ListNode(0),t=d;while(list1!=null&&list2!=null){if(list1.val<=list2.val){t.next=list1;list1=list1.next;}else{t.next=list2;list2=list2.next;}t=t.next;}t.next=list1!=null?list1:list2;return d.next;''',
 '合并两个非递减单链表，返回非递减链表。允许空链表。', '使用哨兵节点，反复取两条链当前较小节点。时间 O(m+n)。',
 [([[1,4],[2,3]],[1,2,3,4]), ([[],[]],[]), ([[],[1]],[1])])
add(2,'ListNode addTwoNumbers(ListNode l1, ListNode l2)', '''ListNode d=new ListNode(0),t=d;int c=0;while(l1!=null||l2!=null||c!=0){int s=c;if(l1!=null){s+=l1.val;l1=l1.next;}if(l2!=null){s+=l2.val;l2=l2.next;}t.next=new ListNode(s%10);t=t.next;c=s/10;}return d.next;''',
 '两个非负整数以低位在前的链表表示，每节点一位。计算和，仍按低位在前返回，输入无多余前导零。', '逐位相加并传递进位，直到两链及进位都处理完。时间 O(max(m,n))。',
 [([[9,9],[1]],[0,0,1]), ([[0],[0]],[0]), ([[2,1],[3,4]],[5,5])])
add(19,'ListNode removeNthFromEnd(ListNode head, int n)', '''ListNode d=new ListNode(0,head),f=d,s=d;for(int i=0;i<n;i++)f=f.next;while(f.next!=null){f=f.next;s=s.next;}s.next=s.next.next;return d.next;''',
 '删除非空链表倒数第 n 个节点并返回头节点，保证 n 合法。', '哨兵与相距 n 的双指针定位前驱。时间 O(n)，空间 O(1)。',
 [([[1,2,3],2],[1,3]), ([[1],1],[]), ([[1,2],2],[2])])
add(24,'ListNode swapPairs(ListNode head)', '''ListNode d=new ListNode(0,head),p=d;while(p.next!=null&&p.next.next!=null){ListNode x=p.next,y=x.next;x.next=y.next;y.next=x;p.next=y;p=x;}return d.next;''',
 '相邻节点两两交换，只能修改连接，不能仅交换数值。奇数个节点时末尾保持原位。', '哨兵节点连接每组交换前后。时间 O(n)，空间 O(1)。',
 [([[1,2,3]],[2,1,3]), ([[]],[]), ([[1,2,3,4]],[2,1,4,3])])
add(25,'ListNode reverseKGroup(ListNode head, int k)', '''ListNode d=new ListNode(0,head),p=d;while(true){ListNode end=p;for(int i=0;i<k&&end!=null;i++)end=end.next;if(end==null)break;ListNode after=end.next,cur=p.next,prev=after,first=cur;while(cur!=after){ListNode next=cur.next;cur.next=prev;prev=cur;cur=next;}p.next=end;p=first;}return d.next;''',
 '每 k 个节点作为一组反转连接，不足 k 个的尾部保持不变。k≥1 且不大于链表长度。', '先检查一组是否足够，再将这一段反转并接回。时间 O(n)，空间 O(1)。',
 [([[1,2,3,4,5],3],[3,2,1,4,5]), ([[1,2],1],[1,2]), ([[1,2],2],[2,1])])
add(138,'Node copyRandomList(Node head)', '''Map<Node,Node>m=new HashMap<>();for(Node n=head;n!=null;n=n.next)m.put(n,new Node(n.val));for(Node n=head;n!=null;n=n.next){m.get(n).next=m.get(n.next);m.get(n).random=m.get(n.random);}return m.get(head);''',
 '深拷贝带 random 指针的无环链表。输入 [节点数组]，每节点为 [值,random下标或null]。复制出的任何节点都不能引用原链表。', '两遍哈希映射，先复制节点，再复制两种边。时间与空间 O(n)。',
 [([[[1,1],[2,0]]],[[1,1],[2,0]]), ([[]],[]), ([[[7,None]]],[[7,None]])],
 driver='Node h=randomList(a.get(0));return randomCopy(h,new Solution().copyRandomList(h));')
add(148,'ListNode sortList(ListNode head)', '''if(head==null||head.next==null)return head;ListNode s=head,f=head.next;while(f!=null&&f.next!=null){s=s.next;f=f.next.next;}ListNode b=s.next;s.next=null;ListNode a=sortList(head);b=sortList(b);ListNode d=new ListNode(0),t=d;while(a!=null&&b!=null){if(a.val<b.val){t.next=a;a=a.next;}else{t.next=b;b=b.next;}t=t.next;}t.next=a!=null?a:b;return d.next;''',
 '将无环单链表按数值非递减排序，返回头节点。', '快慢指针分割后归并排序。时间 O(n log n)，递归栈 O(log n)。',
 [([[4,1,3,2]],[1,2,3,4]), ([[]],[]), ([[2,2,-1]],[-1,2,2])])
add(23,'ListNode mergeKLists(ListNode[] lists)', '''PriorityQueue<ListNode>q=new PriorityQueue<>((a,b)->Integer.compare(a.val,b.val));for(ListNode n:lists)if(n!=null)q.add(n);ListNode d=new ListNode(0),t=d;while(!q.isEmpty()){ListNode n=q.poll();t.next=n;t=n;if(n.next!=null)q.add(n.next);}return d.next;''',
 '将 k 条非递减链表合并为一条非递减链表。输入为 [链表数组]，允许 k=0 或空链表。', '最小堆保存各链当前头节点。总节点数 N，时间 O(N log k)。',
 [([[[1,4],[2,5],[]]],[1,2,4,5]), ([[]],[]), ([[[],[0]]],[0])])
add(146,'''class LRUCache {
  public LRUCache(int capacity) { }
  public int get(int key) { return -1; }
  public void put(int key, int value) { }
}''', '''class LRUCache {
 int cap; LinkedHashMap<Integer,Integer> m=new LinkedHashMap<>(16,0.75f,true);
 public LRUCache(int capacity){cap=capacity;}
 public int get(int key){return m.getOrDefault(key,-1);}
 public void put(int key,int value){m.put(key,value);if(m.size()>cap)m.remove(m.keySet().iterator().next());}
}''',
 '实现固定正容量 LRU 缓存。get 不存在返回 -1；put 插入或更新，超容量淘汰最近最少使用项。操作要求平均 O(1)。输入 [操作名数组,参数数组]，首项为构造器，每次操作输出一个结果，构造及 void 输出 null。',
 '有访问顺序的 LinkedHashMap 对应哈希表加双向链表，每次访问更新新旧顺序。',
 [([['LRUCache','put','put','get','put','get','get'],[[2],[1,7],[2,8],[1],[3,9],[2],[3]]],[None,None,None,7,None,-1,9]),
  ([['LRUCache','put','put','get'],[[1],[1,2],[1,3],[1]]],[None,None,None,3]),
  ([['LRUCache','get'],[[1],[0]]],[None,-1])])
add(94,'List<Integer> inorderTraversal(TreeNode root)', '''List<Integer>r=new ArrayList<>();Deque<TreeNode>s=new ArrayDeque<>();while(root!=null||!s.isEmpty()){while(root!=null){s.push(root);root=root.left;}root=s.pop();r.add(root.val);root=root.right;}return r;''',
 '返回二叉树的中序遍历数值序列。空树返回空数组。', '显式栈模拟递归，顺序为左子树、根、右子树。时间 O(n)。',
 [([[2,1,3]],[1,2,3]), ([[]],[]), ([[1,None,2,3]],[1,3,2])])
add(104,'int maxDepth(TreeNode root)', '''return root==null?0:1+Math.max(maxDepth(root.left),maxDepth(root.right));''',
 '返回从根到最深叶子的节点数，空树深度为零。', '递归取左右子树深度最大值再加一。时间 O(n)，栈 O(h)。',
 [([[1,2,3,None,4]],3), ([[]],0), ([[7]],1)])
add(226,'TreeNode invertTree(TreeNode root)', '''if(root==null)return null;TreeNode t=root.left;root.left=invertTree(root.right);root.right=invertTree(t);return root;''',
 '交换树中每个节点的左右子树，返回根节点。', '递归翻转左右子树后互换。时间 O(n)。',
 [([[1,2,3]],[1,3,2]), ([[]],[]), ([[1,2]],[1,None,2])])
add(101,'boolean isSymmetric(TreeNode root)', '''return root==null||eq(root.left,root.right);}boolean eq(TreeNode a,TreeNode b){if(a==null||b==null)return a==b;return a.val==b.val&&eq(a.left,b.right)&&eq(a.right,b.left);''',
 '判断二叉树是否关于根节点所在轴镜像对称。', '比较一对节点时同时比较外侧和内侧子树。时间 O(n)。',
 [([[1,2,2,3,4,4,3]],True), ([[1,2,2,None,3,None,3]],False), ([[1]],True)])
add(543,'int diameterOfBinaryTree(TreeNode root)', '''int[]b={0};depth(root,b);return b[0];}int depth(TreeNode n,int[]b){if(n==null)return 0;int l=depth(n.left,b),r=depth(n.right,b);b[0]=Math.max(b[0],l+r);return 1+Math.max(l,r);''',
 '返回树中任意两个节点间最长路径的边数。路径不一定经过根。', '后序求高度，左右高度之和更新直径。时间 O(n)。',
 [([[1,2,3,4,5]],3), ([[1]],0), ([[1,2]],1)])
add(102,'List<List<Integer>> levelOrder(TreeNode root)', '''List<List<Integer>>r=new ArrayList<>();if(root==null)return r;Queue<TreeNode>q=new ArrayDeque<>();q.add(root);while(!q.isEmpty()){List<Integer>v=new ArrayList<>();for(int n=q.size();n>0;n--){TreeNode t=q.remove();v.add(t.val);if(t.left!=null)q.add(t.left);if(t.right!=null)q.add(t.right);}r.add(v);}return r;''',
 '按从上到下、每层从左到右返回二叉树的数值，层与层分别存放。', '广度优先搜索，每轮固定处理当前队列长度。时间 O(n)。',
 [([[1,2,3,None,4]],[[1],[2,3],[4]]), ([[]],[]), ([[7]],[[7]])])
add(108,'TreeNode sortedArrayToBST(int[] nums)', '''return make(nums,0,nums.length-1);}TreeNode make(int[]a,int l,int r){if(l>r)return null;int m=(l+r)/2;TreeNode n=new TreeNode(a[m]);n.left=make(a,l,m-1);n.right=make(a,m+1,r);return n;''',
 '将严格递增的非空数组构造成高度平衡二叉搜索树。任意合法树都可以，输出使用层序表示。', '选中点为根，递归构造左右部分。时间 O(n)，栈 O(log n)。',
 [([[-3,-1,2,5]],[-1,-3,2,None,None,None,5]), ([[1]],[1]), ([[1,2]],[1,None,2])], 'BALANCED_BST')
add(98,'boolean isValidBST(TreeNode root)', '''return ok(root,Long.MIN_VALUE,Long.MAX_VALUE);}boolean ok(TreeNode n,long l,long r){return n==null||(l<n.val&&n.val<r&&ok(n.left,l,n.val)&&ok(n.right,n.val,r));''',
 '判断每个节点是否严格大于左子树所有值、严格小于右子树所有值。重复值不合法。', '递归传递开区间边界，使用 long 防止 int 极值溢出。时间 O(n)。',
 [([[2,1,3]],True), ([[5,1,6,None,None,3,7]],False), ([[2,2]],False), ([[2147483647]],True)])
add(230,'int kthSmallest(TreeNode root, int k)', '''Deque<TreeNode>s=new ArrayDeque<>();while(true){while(root!=null){s.push(root);root=root.left;}root=s.pop();if(--k==0)return root.val;root=root.right;}''',
 '在严格二叉搜索树中返回第 k 小的数值，k 从 1 开始且合法。', '中序遍历天然升序，计数到 k 即可停止。时间 O(h+k)。',
 [([[3,1,4,None,2],2],2), ([[1],1],1), ([[2,1,3],3],3)])
add(199,'List<Integer> rightSideView(TreeNode root)', '''List<Integer>r=new ArrayList<>();dfs(root,0,r);return r;}void dfs(TreeNode n,int d,List<Integer>r){if(n==null)return;if(d==r.size())r.add(n.val);dfs(n.right,d+1,r);dfs(n.left,d+1,r);''',
 '返回从右侧观察二叉树时每层可见的最后一个节点值。', '优先访问右子树，每层首次到达的节点就是答案。时间 O(n)。',
 [([[1,2,3,None,5]],[1,3,5]), ([[]],[]), ([[1,2]],[1,2])])
add(114,'void flatten(TreeNode root)', '''for(TreeNode n=root;n!=null;n=n.right)if(n.left!=null){TreeNode p=n.left;while(p.right!=null)p=p.right;p.right=n.right;n.right=n.left;n.left=null;}''',
 '原地将二叉树按前序遍历展开：所有 left 为 null，right 指向下一个节点。返回结果仍按二叉树层序序列化。', '将原右子树接到左子树最右端，再把左子树移到右侧。时间 O(n)，空间 O(1)。',
 [([[1,2,5,3,4,None,6]],[1,None,2,None,3,None,4,None,5,None,6]), ([[]],[]), ([[1]],[1])])
add(105,'TreeNode buildTree(int[] preorder, int[] inorder)', '''Map<Integer,Integer>m=new HashMap<>();for(int i=0;i<inorder.length;i++)m.put(inorder[i],i);return build(preorder,new int[]{0},0,inorder.length-1,m);}TreeNode build(int[]p,int[]i,int l,int r,Map<Integer,Integer>m){if(l>r)return null;TreeNode n=new TreeNode(p[i[0]++]);int k=m.get(n.val);n.left=build(p,i,l,k-1,m);n.right=build(p,i,k+1,r,m);return n;''',
 '由同一棵树的前序和中序数组重建二叉树，数值互不相同，保证输入合法。', '前序确定根，中序位置确定左右区间。哈希表使查找位置 O(1)，总时间 O(n)。',
 [([[2,1,3],[1,2,3]],[2,1,3]), ([[-1],[-1]],[-1]), ([[1,2],[1,2]],[1,None,2])])
add(437,'int pathSum(TreeNode root, int targetSum)', '''Map<Long,Integer>m=new HashMap<>();m.put(0L,1);return dfs(root,0L,targetSum,m);}int dfs(TreeNode n,long s,int t,Map<Long,Integer>m){if(n==null)return 0;s+=n.val;int r=m.getOrDefault(s-t,0);m.merge(s,1,Integer::sum);r+=dfs(n.left,s,t,m)+dfs(n.right,s,t,m);m.put(s,m.get(s)-1);return r;''',
 '统计树中向下连续路径的数值和等于 targetSum 的数量。路径可从任意节点开始结束，但不能向上。', '深度优先遍历维护当前路径的前缀和计数，退出节点时回溯。使用 long 累加。时间 O(n)。',
 [([[1,1,1],2],2), ([[0,0,0],0],5), ([[],0],0)])
add(236,'TreeNode lowestCommonAncestor(TreeNode root, TreeNode p, TreeNode q)', '''if(root==null||root==p||root==q)return root;TreeNode l=lowestCommonAncestor(root.left,p,q),r=lowestCommonAncestor(root.right,p,q);return l!=null&&r!=null?root:l!=null?l:r;''',
 '树节点值唯一。给定 [层序树,p的值,q的值]，p、q 为树内两个不同节点，求最近公共祖先，输出祖先的值。', '左右子树均找到目标时当前节点为祖先；否则向上传递找到的一侧。时间 O(n)。',
 [([[3,5,1,6,2,0,8,None,None,7,4],5,4],5), ([[2,1,3],1,3],2), ([[1,2],1,2],1)],
 driver='TreeNode r=tree(a.get(0));TreeNode z=new Solution().lowestCommonAncestor(r,find(r,num(a.get(1))),find(r,num(a.get(2))));return z==null?null:z.val;')
add(124,'int maxPathSum(TreeNode root)', '''int[]b={Integer.MIN_VALUE};gain(root,b);return b[0];}int gain(TreeNode n,int[]b){if(n==null)return 0;int l=Math.max(0,gain(n.left,b)),r=Math.max(0,gain(n.right,b));b[0]=Math.max(b[0],n.val+l+r);return n.val+Math.max(l,r);''',
 '求非空二叉树中任意非空简单路径的最大节点和。路径可以不经过根。', '每个节点向父节点贡献单侧最大增益，完整答案可以连接两侧，负增益舍弃。时间 O(n)。',
 [([[-3]],-3), ([[1,2,3]],6), ([[-10,9,20,None,None,15,7]],42)])
add(200,'int numIslands(char[][] grid)', '''int c=0;for(int i=0;i<grid.length;i++)for(int j=0;j<grid[0].length;j++)if(grid[i][j]=='1'){c++;sink(grid,i,j);}return c;}void sink(char[][]g,int i,int j){if(i<0||j<0||i==g.length||j==g[0].length||g[i][j]!='1')return;g[i][j]='0';sink(g,i-1,j);sink(g,i+1,j);sink(g,i,j-1);sink(g,i,j+1);''',
 '字符矩阵中 "1" 是陆地、"0" 是水，计算四方向相连的陆地区域数量。输入矩阵非空。', '遍历遇到陆地即计数并洪水填充整座岛。时间 O(mn)。',
 [([[['1','0'],['0','1']]],2), ([[['0','0']]],0), ([[['1','1'],['1','1']]],1)])
add(994,'int orangesRotting(int[][] grid)', '''Queue<int[]>q=new ArrayDeque<>();int fresh=0,time=0;for(int i=0;i<grid.length;i++)for(int j=0;j<grid[0].length;j++){if(grid[i][j]==2)q.add(new int[]{i,j});if(grid[i][j]==1)fresh++;}int[]d={1,0,-1,0,1};while(fresh>0&&!q.isEmpty()){for(int n=q.size();n>0;n--){int[]p=q.remove();for(int k=0;k<4;k++){int x=p[0]+d[k],y=p[1]+d[k+1];if(x>=0&&y>=0&&x<grid.length&&y<grid[0].length&&grid[x][y]==1){grid[x][y]=2;fresh--;q.add(new int[]{x,y});}}}time++;}return fresh==0?time:-1;''',
 '矩阵 0 为空、1 为新鲜橘子、2 为腐烂橘子。每分钟腐烂向四邻传播。求全部腐烂的最少分钟，无解 -1，没有新鲜橘子时为 0。', '多源 BFS，每一层代表一分钟。时间 O(mn)。',
 [([[[2,1,1]]],2), ([[[2,0,1]]],-1), ([[[0,2]]],0)])
add(207,'boolean canFinish(int numCourses, int[][] prerequisites)', '''List<List<Integer>>g=new ArrayList<>();for(int i=0;i<numCourses;i++)g.add(new ArrayList<>());int[]in=new int[numCourses];for(int[]p:prerequisites){g.get(p[1]).add(p[0]);in[p[0]]++;}Queue<Integer>q=new ArrayDeque<>();for(int i=0;i<numCourses;i++)if(in[i]==0)q.add(i);int n=0;while(!q.isEmpty()){int x=q.remove();n++;for(int y:g.get(x))if(--in[y]==0)q.add(y);}return n==numCourses;''',
 '课程编号 0 到 numCourses-1，先修关系 [a,b] 表示学 a 前须学 b。判断能否修完所有课程。', '拓扑排序反复移除入度零节点，检查是否处理完全部节点。时间 O(V+E)。',
 [([3,[[1,0],[2,1]]],True), ([2,[[0,1],[1,0]]],False), ([1,[]],True)])
add(208,'''class Trie {
  public Trie() { }
  public void insert(String word) { }
  public boolean search(String word) { return false; }
  public boolean startsWith(String prefix) { return false; }
}''', '''class Trie {
 Trie[] next=new Trie[26];boolean end;
 public Trie(){}
 public void insert(String word){Trie n=this;for(char c:word.toCharArray()){if(n.next[c-'a']==null)n.next[c-'a']=new Trie();n=n.next[c-'a'];}n.end=true;}
 Trie walk(String s){Trie n=this;for(char c:s.toCharArray()){n=n.next[c-'a'];if(n==null)return null;}return n;}
 public boolean search(String word){Trie n=walk(word);return n!=null&&n.end;}
 public boolean startsWith(String prefix){return walk(prefix)!=null;}
}''',
 '实现小写单词前缀树：insert 插入，search 判断完整词，startsWith 判断前缀。输入 [操作名数组,参数数组]，首项为 Trie 构造，void 输出 null。',
 '每节点最多 26 条子边，终止标记区分完整词与前缀。每次操作 O(字符串长度)。',
 [([['Trie','insert','search','search','startsWith'],[[],['cat'],['cat'],['ca'],['ca']]],[None,None,True,False,True]),
  ([['Trie','search'],[[],['x']]],[None,False]),
  ([['Trie','insert','insert','search'],[[],['a'],['ab'],['a']]],[None,None,None,True])])
