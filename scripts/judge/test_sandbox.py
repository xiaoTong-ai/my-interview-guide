"""RUN_JUDGE_INTEGRATION=1 python -m unittest discover -s scripts/judge -p test_sandbox.py -v"""
import json
import os
from pathlib import Path
import sqlite3
import unittest
import server


@unittest.skipUnless(os.environ.get('RUN_JUDGE_INTEGRATION') == '1', 'Explicit real Docker test opt-in required')
class SandboxTests(unittest.TestCase):
    def execute(self, body, value=''):
        result = server.compile_code('public class Main { public static void main(String[] args) throws Exception {' + body + '}}')
        self.assertEqual(result['status'], 'READY', result)
        try:
            return server.run(result['id'], value)
        finally:
            server.remove(result['id'])

    def tearDown(self):
        for job in list(server.JOBS):
            server.remove(job)

    def test_correct_and_wrong_output_are_real(self):
        self.assertEqual(self.execute('System.out.println(new java.util.Scanner(System.in).nextInt()+1);', '2')['output'], '3\n')
        self.assertEqual(self.execute('System.out.println("wrong");')['output'], 'wrong\n')

    def test_compile_error(self):
        self.assertEqual(server.compile_code('invalid java')['status'], 'COMPILE_ERROR')

    def test_infinite_loop(self):
        self.assertEqual(self.execute('while(true){}')['status'], 'TIME_LIMIT')

    def test_out_of_memory(self):
        self.assertEqual(self.execute('java.util.List<byte[]> v=new java.util.ArrayList<>();while(true)v.add(new byte[10000000]);')['status'], 'MEMORY_LIMIT')

    def test_output_limit(self):
        self.assertEqual(self.execute('while(true)System.out.println("01234567890123456789");')['status'], 'OUTPUT_LIMIT')

    def test_no_network_or_platform_credentials(self):
        result = self.execute('''
          System.out.println(System.getenv("JUDGE_TOKEN"));
          System.out.println(System.getenv("ALGORITHM_JUDGE_TOKEN"));
          System.out.println(java.nio.file.Files.exists(java.nio.file.Path.of("/var/run/docker.sock")));
          System.out.println(java.nio.file.Files.exists(java.nio.file.Path.of("/work/.env")));
          try { new java.net.Socket().connect(new java.net.InetSocketAddress("1.1.1.1",80),500);System.out.println("NETWORK_ACCESS"); }
          catch(java.io.IOException e){System.out.println("BLOCKED");}
          try {java.nio.file.Files.writeString(java.nio.file.Path.of("/etc/escape-test"),"bad");System.out.println("WRITE_ACCESS");}
          catch(java.io.IOException e){System.out.println("READ_ONLY");}
        ''')
        self.assertEqual(result['status'], 'OK', result)
        self.assertEqual(result['output'], 'null\nnull\nfalse\nfalse\nBLOCKED\nREAD_ONLY\n')

    def test_runtime_limits_are_applied(self):
        compiled = server.compile_code('public class Main { public static void main(String[] a) {} }')
        container = server.new_container()
        self.addCleanup(lambda: server.command(['rm', '-f', container]))
        data = server.command(['inspect', container])
        config = json.loads(data['out'])[0]
        self.assertEqual(config['Config']['User'], '65534:65534')
        limits = config['HostConfig']
        self.assertEqual(limits['NetworkMode'], 'none')
        self.assertTrue(limits['ReadonlyRootfs'])
        self.assertEqual(limits['PidsLimit'], 64)
        self.assertEqual(limits['Memory'], 384 * 1024 * 1024)
        self.assertEqual(limits['MemorySwap'], limits['Memory'])
        self.assertEqual(limits['NanoCpus'], 1000000000)
        self.assertIn('ALL', limits['CapDrop'])
        self.assertTrue(all(m['Type'] == 'tmpfs' for m in config['Mounts']))

    def test_compile_once_run_cases_in_isolated_containers(self):
        compiled = server.compile_code('''public class Main {
          public static void main(String[] args) throws Exception {
            var p=java.nio.file.Path.of("/work/previous-case");
            System.out.println(java.nio.file.Files.exists(p));
            java.nio.file.Files.writeString(p,"modified");
          }
        }''')
        self.assertEqual(compiled['status'], 'READY', compiled)
        self.addCleanup(lambda: server.remove(compiled['id']))
        for _ in range(2):
            result=server.run(compiled['id'], '')
            self.assertEqual(result['status'], 'OK', result)
            self.assertEqual(result['output'], 'false\n')

    def test_seed_references(self):
        migration = Path(__file__).resolve().parents[2] / 'app/src/main/resources/db/migration/V20261216__algorithm_practice.sql'
        database = sqlite3.connect(':memory:')
        database.executescript(migration.read_text(encoding='utf-8'))
        rows = database.execute('select id,reference_code,tests_json from algorithm_problems').fetchall()
        self.assertEqual(len(rows), 3)
        for key, code, encoded in rows:
            compiled = server.compile_code(code)
            self.assertEqual(compiled['status'], 'READY', compiled)
            try:
                for case in json.loads(encoded):
                    with self.subTest(problem=key, case=case):
                        result = server.run(compiled['id'], case['input'])
                        self.assertEqual(result['status'], 'OK', result)
                        self.assertEqual(result['output'].rstrip(), case['output'].rstrip())
            finally:
                server.remove(compiled['id'])


if __name__ == '__main__':
    unittest.main()
