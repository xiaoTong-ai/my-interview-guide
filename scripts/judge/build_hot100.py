"""Build the versioned, locally authored Hot100 teaching dataset. No scraped statements."""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'app/src/main/resources/algorithms'
manifest = json.loads((OUT / 'hot100-manifest.json').read_text(encoding='utf-8'))
entries = {}


def add(number, signature, body, description, explanation, cases, checker='JSON', driver=None):
    entries[str(number)] = dict(signature=signature, body=body, description=description,
        explanation=explanation, cases=cases, checker=checker, driver=driver)


add(1, 'int[] twoSum(int[] nums, int target)', '''Map<Integer,Integer> m=new HashMap<>(); for(int i=0;i<nums.length;i++){if(m.containsKey(target-nums[i]))return new int[]{m.get(target-nums[i]),i};m.put(nums[i],i);}return new int[0];''',
    '在整数数组中寻找两个不同位置，使对应数值相加等于 target。保证恰有一组解，返回两个下标，顺序不限。', '哈希表保存已访问数值的位置，查找目标差值。时间 O(n)，空间 O(n)。',
    [([[4,1,7,2],9],[2,3]), ([[3,3],6],[0,1]), ([[-3,5,1],2],[0,1])], 'UNORDERED')
add(49, 'List<List<String>> groupAnagrams(String[] strs)', '''Map<String,List<String>> m=new HashMap<>();for(String s:strs){char[] c=s.toCharArray();Arrays.sort(c);m.computeIfAbsent(new String(c),k->new ArrayList<>()).add(s);}return new ArrayList<>(m.values());''',
    '将小写字符串数组按字母重排后相同的关系分组。组内及组间顺序不限，重复字符串需要保留。', '排序后的字符序列作为分组键。时间 O(n k log k)。',
    [([['ab','ba','x']], [['ab','ba'],['x']]), ([['','']], [['','']]), ([['a','b','a']], [['a','a'],['b']])], 'GROUPS')
add(128, 'int longestConsecutive(int[] nums)', '''Set<Integer>s=new HashSet<>();for(int x:nums)s.add(x);int best=0;for(int x:s)if(!s.contains(x-1)){int y=x;while(s.contains(y))y++;best=Math.max(best,y-x);}return best;''',
    '返回数组中数值连续的最长序列长度。元素不必在原数组中相邻，重复值只计一次。要求平均 O(n) 时间。', '只从没有前驱的数开始扩展，哈希集合去重。',
    [([[8,2,4,3,3]],3), ([[]],0), ([[-2,0,-1,5]],3)])
add(283, 'void moveZeroes(int[] nums)', '''int j=0;for(int x:nums)if(x!=0)nums[j++]=x;while(j<nums.length)nums[j++]=0;''',
    '原地将所有零移到数组末尾，非零元素保持原相对顺序。', '写指针依次写入非零值，再补零。时间 O(n)，额外空间 O(1)。',
    [([[0,4,0,2]],[4,2,0,0]), ([[0]],[0]), ([[2,1]],[2,1])])
add(11, 'int maxArea(int[] height)', '''int l=0,r=height.length-1,b=0;while(l<r){b=Math.max(b,(r-l)*Math.min(height[l],height[r]));if(height[l]<height[r])l++;else r--;}return b;''',
    '选择两条竖线与横轴组成容器，线高由非负数组给出。返回最大容积，至少两条线。', '两端向内移动较短边，保留可能改善最小高度的选择。时间 O(n)。',
    [([[2,5,3,6]],10), ([[1,1]],1), ([[0,0,0]],0)])
add(15, 'List<List<Integer>> threeSum(int[] nums)', '''Arrays.sort(nums);List<List<Integer>>r=new ArrayList<>();for(int i=0;i<nums.length-2;i++){if(i>0&&nums[i]==nums[i-1])continue;int l=i+1,h=nums.length-1;while(l<h){int s=nums[i]+nums[l]+nums[h];if(s==0){r.add(Arrays.asList(nums[i],nums[l],nums[h]));int a=nums[l],b=nums[h];while(l<h&&nums[l]==a)l++;while(l<h&&nums[h]==b)h--;}else if(s<0)l++;else h--;}}return r;''',
    '找出所有由三个不同位置组成且和为零的三元组。结果按数值去重，各层顺序不限。', '排序后固定首数，双指针寻找另外两数并跳过重复。时间 O(n²)。',
    [([[-2,0,2,1,1]], [[-2,0,2],[-2,1,1]]), ([[0,0,0,0]],[[0,0,0]]), ([[1,2]],[])], 'GROUPS')
add(42, 'int trap(int[] height)', '''int l=0,r=height.length-1,a=0,b=0,res=0;while(l<=r){if(a<=b){a=Math.max(a,height[l]);res+=a-height[l++];}else{b=Math.max(b,height[r]);res+=b-height[r--];}}return res;''',
    '数组描述单位宽度柱子的非负高度。计算下雨后可以积存的总水量。', '两侧最大高度中的较小者确定当前可蓄水高度。时间 O(n)，空间 O(1)。',
    [([[3,0,2,0,4]],7), ([[1,2,3]],0), ([[2,0,2]],2)])
add(3, 'int lengthOfLongestSubstring(String s)', '''Map<Character,Integer>m=new HashMap<>();int l=0,b=0;for(int i=0;i<s.length();i++){l=Math.max(l,m.getOrDefault(s.charAt(i),-1)+1);m.put(s.charAt(i),i);b=Math.max(b,i-l+1);}return b;''',
    '求字符串中不含重复字符的最长连续片段长度。输入使用 ASCII 字符，可为空。', '滑动窗口记录每个字符最后出现位置，左边界只能向右移动。时间 O(n)。',
    [(['abba'],2), ([''],0), (['a b!a'],4)])
add(438, 'List<Integer> findAnagrams(String s, String p)', '''List<Integer>r=new ArrayList<>();int[]c=new int[26];for(char x:p.toCharArray())c[x-'a']++;for(int i=0;i<s.length();i++){c[s.charAt(i)-'a']--;if(i>=p.length())c[s.charAt(i-p.length())-'a']++;if(i>=p.length()-1){boolean ok=true;for(int x:c)if(x!=0)ok=false;if(ok)r.add(i-p.length()+1);}}return r;''',
    '在小写字符串 s 中找出所有长度等于非空 p 且字符计数相同的片段，返回起始下标，按升序输出。', '固定长度窗口维护 26 个字符的计数差。时间 O(26n)。',
    [(['abab','ab'],[0,1,2]), (['a','aa'],[]), (['baa','aa'],[1])])
add(560, 'int subarraySum(int[] nums, int k)', '''Map<Integer,Integer>m=new HashMap<>();m.put(0,1);int s=0,r=0;for(int x:nums){s+=x;r+=m.getOrDefault(s-k,0);m.merge(s,1,Integer::sum);}return r;''',
    '统计和等于 k 的非空连续子数组数量。数组可以包含负数和零。', '前缀和差为 k，哈希表保存每个历史前缀和出现次数。时间 O(n)。',
    [([[1,-1,1],1],3), ([[0,0,0],0],6), ([[2,3],9],0)])
add(239, 'int[] maxSlidingWindow(int[] nums, int k)', '''Deque<Integer>d=new ArrayDeque<>();int[]r=new int[nums.length-k+1];for(int i=0;i<nums.length;i++){while(!d.isEmpty()&&d.peekFirst()<=i-k)d.pollFirst();while(!d.isEmpty()&&nums[d.peekLast()]<=nums[i])d.pollLast();d.addLast(i);if(i>=k-1)r[i-k+1]=nums[d.peekFirst()];}return r;''',
    '给定非空数组及 1≤k≤数组长度，返回每个长度 k 连续窗口的最大值。', '单调递减双端队列存下标，及时移除过期元素。时间 O(n)。',
    [([[4,2,2,5,1],3],[4,5,5]), ([[-2,-1],1],[-2,-1]), ([[2,1],2],[2])])
add(76, 'String minWindow(String s, String t)', '''int[]c=new int[128];for(char x:t.toCharArray())c[x]++;int need=t.length(),l=0,start=0,len=Integer.MAX_VALUE;for(int r=0;r<s.length();r++){if(c[s.charAt(r)]-->0)need--;while(need==0){if(r-l+1<len){len=r-l+1;start=l;}if(++c[s.charAt(l++)]>0)need++;}}return len==Integer.MAX_VALUE?"":s.substring(start,start+len);''',
    '在 ASCII 字符串 s 中找出包含 t 所有字符及重复次数的最短连续片段，t 非空。无解返回空串。存在多个最短解时任意一个都可。', '滑动窗口先扩展到覆盖目标，再尽量收缩。时间 O(n+m)。',
    [(['cabba','ab'],'ab'), (['a','aa'],''), (['aa','aa'],'aa')], 'MIN_WINDOW')
add(53, 'int maxSubArray(int[] nums)', '''int cur=nums[0],best=cur;for(int i=1;i<nums.length;i++){cur=Math.max(nums[i],cur+nums[i]);best=Math.max(best,cur);}return best;''',
    '返回非空整数数组中非空连续子数组的最大和。', '以当前位置结尾的最佳和只需决定延续前段或重新开始。时间 O(n)。',
    [([[-4,-1,-7]],-1), ([[3,-2,4,-1]],5), ([[0]],0)])
add(56, 'int[][] merge(int[][] intervals)', '''Arrays.sort(intervals,(a,b)->Integer.compare(a[0],b[0]));List<int[]>r=new ArrayList<>();for(int[]a:intervals){if(r.isEmpty()||r.get(r.size()-1)[1]<a[0])r.add(a.clone());else r.get(r.size()-1)[1]=Math.max(r.get(r.size()-1)[1],a[1]);}return r.toArray(new int[0][]);''',
    '合并所有相交的闭区间，端点接触也视为相交。返回互不相交的区间，顺序不限。', '按左端点排序，逐段扩展当前右端点。时间 O(n log n)。',
    [([[[4,6],[1,4],[9,10]]],[[1,6],[9,10]]), ([[[1,8],[2,3]]],[[1,8]]), ([[[2,2]]],[[2,2]])], 'UNORDERED')
add(189, 'void rotate(int[] nums, int k)', '''k%=nums.length;rev(nums,0,nums.length-1);rev(nums,0,k-1);rev(nums,k,nums.length-1);}void rev(int[]a,int l,int r){while(l<r){int t=a[l];a[l++]=a[r];a[r--]=t;}''',
    '将非空数组原地向右循环移动 k 位，k 为非负整数。', '整体反转后反转两段。时间 O(n)，额外空间 O(1)。',
    [([[1,2,3,4],2],[3,4,1,2]), ([[8],5],[8]), ([[1,2,3],0],[1,2,3])])
add(238, 'int[] productExceptSelf(int[] nums)', '''int[]r=new int[nums.length];int p=1;for(int i=0;i<nums.length;i++){r[i]=p;p*=nums[i];}p=1;for(int i=nums.length-1;i>=0;i--){r[i]*=p;p*=nums[i];}return r;''',
    '为每个位置计算其他所有元素的乘积。至少两个元素，前后缀乘积均在 int 范围内。不可使用除法。', '输出数组先存前缀积，再乘上后缀积。时间 O(n)。',
    [([[2,3,4]],[12,8,6]), ([[0,2,3]],[6,0,0]), ([[0,0]],[0,0])])
add(41, 'int firstMissingPositive(int[] nums)', '''int n=nums.length;for(int i=0;i<n;i++)while(nums[i]>0&&nums[i]<=n&&nums[nums[i]-1]!=nums[i]){int j=nums[i]-1,t=nums[j];nums[j]=nums[i];nums[i]=t;}for(int i=0;i<n;i++)if(nums[i]!=i+1)return i+1;return n+1;''',
    '找出数组未包含的最小正整数。要求 O(n) 时间和 O(1) 额外空间，可以修改数组。', '将范围内的数 x 交换到下标 x-1，随后找首个错位。',
    [([[3,4,-1,1]],2), ([[1,2,3]],4), ([[2,2]],1)])
add(73, 'void setZeroes(int[][] matrix)', '''int m=matrix.length,n=matrix[0].length;boolean row=false,col=false;for(int x:matrix[0])if(x==0)row=true;for(int[]a:matrix)if(a[0]==0)col=true;for(int i=1;i<m;i++)for(int j=1;j<n;j++)if(matrix[i][j]==0){matrix[i][0]=0;matrix[0][j]=0;}for(int i=1;i<m;i++)for(int j=1;j<n;j++)if(matrix[i][0]==0||matrix[0][j]==0)matrix[i][j]=0;if(row)Arrays.fill(matrix[0],0);if(col)for(int[]a:matrix)a[0]=0;''',
    '若矩阵某个元素原来为零，将它所在整行整列置零。矩阵非空，要求原地修改，额外空间 O(1)。', '首行首列作为标记，单独保存其原始零状态。',
    [([[[1,2],[0,4]]],[[0,2],[0,0]]), ([[[0]]],[[0]]), ([[[1,0,3]]],[[0,0,0]])])
add(54, 'List<Integer> spiralOrder(int[][] matrix)', '''List<Integer>r=new ArrayList<>();int t=0,b=matrix.length-1,l=0,h=matrix[0].length-1;while(t<=b&&l<=h){for(int j=l;j<=h;j++)r.add(matrix[t][j]);t++;for(int i=t;i<=b;i++)r.add(matrix[i][h]);h--;if(t<=b){for(int j=h;j>=l;j--)r.add(matrix[b][j]);b--;}if(l<=h){for(int i=b;i>=t;i--)r.add(matrix[i][l]);l++;}}return r;''',
    '将非空矩形矩阵按从左上角开始、顺时针向内的螺旋顺序展开。', '维护上下左右边界，每走完一边收缩对应边界。时间 O(mn)。',
    [([[[1,2,3],[4,5,6]]],[1,2,3,6,5,4]), ([[[1],[2]]],[1,2]), ([[[7]]],[7])])
add(48, 'void rotate(int[][] matrix)', '''int n=matrix.length;for(int i=0;i<n;i++)for(int j=i+1;j<n;j++){int t=matrix[i][j];matrix[i][j]=matrix[j][i];matrix[j][i]=t;}for(int[]a:matrix)for(int l=0,r=n-1;l<r;l++,r--){int t=a[l];a[l]=a[r];a[r]=t;}''',
    '将非空 n×n 方阵原地顺时针旋转 90 度。不可另分配一个矩阵。', '先沿主对角线转置，再反转每一行。时间 O(n²)。',
    [([[[1,2],[3,4]]],[[3,1],[4,2]]), ([[[9]]],[[9]]), ([[[1,2,3],[4,5,6],[7,8,9]]],[[7,4,1],[8,5,2],[9,6,3]])])
for number in [240,74]:
    add(number, 'boolean searchMatrix(int[][] matrix, int target)', '''int i=0,j=matrix[0].length-1;while(i<matrix.length&&j>=0){if(matrix[i][j]==target)return true;if(matrix[i][j]>target)j--;else i++;}return false;''',
        ('每行从左至右、每列从上至下递增。' if number==240 else '各行递增，下一行首元素大于上一行末元素。')+'判断非空矩阵是否含 target。', '从右上角出发，每次排除一行或一列。时间 O(m+n)。74 也可将矩阵视为有序数组进行二分。',
        [([[[1,3],[5,7]],5],True), ([[[1,3],[5,7]],4],False), ([[[2]],2],True)])

# Remaining entries are in a separate source file to keep topic groups reviewable.
exec((Path(__file__).with_name('hot100_linked_tree.py')).read_text(encoding='utf-8'))
exec((Path(__file__).with_name('hot100_search_dp.py')).read_text(encoding='utf-8'))


def build():
    result=[]
    conversions={'int[]':'ints','int[][]':'matrix','String':'str','String[]':'strings',
                 'int':'num','ListNode':'list','TreeNode':'tree','char[][]':'chars',
                 'List<String>':'stringList','ListNode[]':'lists','Node':'randomList'}
    for order,q in enumerate(manifest['questions'],1):
        number=q['questionFrontendId']; e=entries[number]
        sig=e['signature']; match=re.fullmatch(r'(.*?) (\w+)\((.*?)\)',sig)
        if match:
            returns,method,params=match.groups()
            args=[p.rsplit(' ',1) for p in params.split(', ') if p]
            variables=' '.join(f'{t} {n}={conversions[t]}(a.get({i}));' for i,(t,n) in enumerate(args))
            call=f'new Solution().{method}('+','.join(n for _,n in args)+')'
            driver=variables+' '+(call+'; return nodeResult('+args[0][1]+');' if returns=='void' else 'return nodeResult('+call+');')
            code='class Solution {\n  public '+sig+' {\n    '+e['body']+'\n  }\n}'
            starter='class Solution {\n  public '+sig+' {\n    // 在此编写解法\n    throw new UnsupportedOperationException("待实现");\n  }\n}'
        else:
            code=e['body'];starter=e['signature'];driver='return design(a);'
        cases=[dict(input=json.dumps(a,ensure_ascii=False,separators=(',',':')),output=json.dumps(b,ensure_ascii=False,separators=(',',':'))) for a,b in e['cases']]
        result.append(dict(id='lc-'+number,number=int(number),order=order,title=q['translatedTitle'],
            difficulty=q['difficulty'],tags='Hot100,'+q['category'],category=q['category'],
            description=e['description']+'\n\n输入格式：JSON 参数数组，参数顺序见方法签名。链表用数值数组，二叉树用层序数组（null 表示空节点）。'+
                '\n本地测试使用符合题意且结果在 Java 返回类型范围内的数据；完整原始约束见来源链接。',
            starter=starter,referenceCode=code,explanation=e['explanation'],samples=cases[:1],tests=cases[1:],
            source='https://leetcode.cn/problems/'+q['titleSlug']+'/',
            license='题意改写、参考实现与测试用例由本项目编写；原题权利归原作者',
            driver=e['driver'] or driver,checker=e['checker']))
    assert len(entries)==len(result)==100
    (OUT/'hot100-v1.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print('Built 100 executable problems')


if __name__=='__main__':
    build()
