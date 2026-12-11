"""Integration checks against the packaged application and a disposable Compose database."""
import argparse
from contextlib import contextmanager
from http.cookiejar import CookieJar
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import time
from unittest import TestCase
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import build_opener, HTTPCookieProcessor, ProxyHandler, Request
from uuid import uuid4

ROOT = Path(__file__).resolve().parents[1]
JAR = ROOT / 'target/Katya-Project-1.0-SNAPSHOT.jar'
DOCKER = ['docker', 'compose', 'exec', '-T', 'postgres']
check = TestCase()


class Client:
    def __init__(self, base):
        self.base = base
        self.http = build_opener(ProxyHandler({}), HTTPCookieProcessor(CookieJar()))

    def call(self, method, path, status, data=None, csrf=True):
        headers = {}
        if csrf and method != 'GET':
            token = self.call('GET', '/auth/csrf', 200)
            headers[token['headerName']] = token['token']
        body = None
        if data is not None:
            if path == '/auth/login':
                body = urlencode(data).encode()
                headers['Content-Type'] = 'application/x-www-form-urlencoded'
            else:
                body = json.dumps(data).encode()
                headers['Content-Type'] = 'application/json'
        request = Request(self.base + '/api' + path, method=method, headers=headers, data=body)
        try:
            response = self.http.open(request, timeout=5)
        except HTTPError as error:
            response = error
        with response:
            check.assertEqual(response.status, status, f'{method} {path}')
            if status < 300 and status != 204:
                return json.load(response)

    def login(self, role, env):
        email = role + '@dormhub.test'
        self.call('POST', '/auth/login', 204, {
            'email': email, 'password': env[f'DEMO_{role.upper()}_PASSWORD']
        })
        check.assertEqual(self.call('GET', '/auth/me', 200)['role'], role.upper())


@contextmanager
def server(database, env):
    args = ['java', '-jar', str(JAR), '--server.address=127.0.0.1', '--server.port=0',
            '--spring.profiles.active=demo', '--spring.output.ansi.enabled=never',
            f'--spring.datasource.url=jdbc:postgresql://localhost:5432/{database}']
    with tempfile.TemporaryDirectory() as directory:
        log = Path(directory) / 'spring.log'
        with log.open('w') as stream:
            process = subprocess.Popen(args, env=env, stdout=stream, stderr=subprocess.STDOUT)
        try:
            deadline = time.monotonic() + 60
            while process.poll() is None and time.monotonic() < deadline:
                output = log.read_text()
                port = re.search(r'Tomcat started on port (\d+)', output)
                if port and 'Started Main' in output:
                    base = 'http://127.0.0.1:' + port[1]
                    # DemoAccounts runs after the startup message; wait for its transaction.
                    try:
                        if env.get('DEMO_ADMIN_PASSWORD'):
                            Client(base).login('admin', env)
                        else:
                            folder = Path(env['DEMO_CREDENTIALS_DIR'])
                            for role in ('admin', 'student'):
                                password_file = folder / (role + '.password')
                                check.assertEqual(password_file.stat().st_mode & 0o777, 0o600)
                                Client(base).login(role, {'DEMO_' + role.upper() + '_PASSWORD':
                                                         password_file.read_text().strip()})
                        break
                    except (AssertionError, FileNotFoundError, URLError):
                        pass
                time.sleep(.25)
            else:
                raise RuntimeError('Application startup failed:\n' + log.read_text()[-4000:])
            yield base
        finally:
            process.terminate()
            try:
                process.wait(timeout=20)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()


def run(browser, credentials_dir):
    if not JAR.is_file():
        raise SystemExit('Сначала выполните mvn package.')
    database = 'dormhub_it_' + uuid4().hex
    env = dict(os.environ, DEMO_ADMIN_PASSWORD='', DEMO_STUDENT_PASSWORD='',
               DEMO_CREDENTIALS_DIR=credentials_dir)
    subprocess.run(DOCKER + ['createdb', '-U', 'postgres', database], cwd=ROOT, check=True)
    try:
        with server(database, env) as base:
            admin, student = Client(base), Client(base)
            check.assertEqual(admin.call('GET', '/news', 200), [])
            admin.call('GET', '/auth/me', 401)
            credentials = {f'DEMO_{role.upper()}_PASSWORD':
                           (Path(credentials_dir) / (role + '.password')).read_text().strip()
                           for role in ('admin', 'student')}
            check.assertNotEqual(*credentials.values())
            admin.login('admin', credentials)
            student.login('student', credentials)
            data = {'title': ' Собрание этажа ', 'content': 'В 18:00 у вахты'}
            row = admin.call('POST', '/news', 201, data)
            check.assertEqual(row['title'], data['title'].strip())
            path = f"/news/{row['id']}"
            admin.call('POST', '/news', 400, dict(data, title=' '))
            admin.call('PUT', path, 400, dict(data, content='а' * 4001))
            student.call('PUT', path, 403, data)
            student.call('DELETE', path, 403)
            admin.call('DELETE', path, 403, csrf=False)
            updated = admin.call('PUT', path, 200, dict(data, content='В 19:00 у вахты'))
            check.assertEqual(updated['createdAt'], row['createdAt'])
            check.assertIsNotNone(updated['updatedAt'])
            check.assertEqual(updated['content'], 'В 19:00 у вахты')
            print('PASS: публикация, валидация, редактирование, роли и CSRF', flush=True)
        with server(database, env) as base:
            admin = Client(base)
            check.assertEqual(admin.call('GET', '/news', 200), [updated])
            admin.login('admin', credentials)
            admin.call('DELETE', path, 204)
            admin.call('DELETE', path, 404)
            check.assertEqual(admin.call('GET', '/news', 200), [])
            admin.call('POST', '/auth/logout', 204)
            admin.call('GET', '/auth/me', 401)
            print('PASS: повторный запуск, чтение из PostgreSQL, удаление и выход', flush=True)
            if browser:
                subprocess.run(['node', str(ROOT / 'tests/offline.cjs'), base], env=env | credentials, check=True)
    finally:
        subprocess.run(DOCKER + ['dropdb', '-U', 'postgres', database], cwd=ROOT, check=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--browser', action='store_true', help='also run the offline Chromium scenario')
    with tempfile.TemporaryDirectory() as credentials_dir:
        run(parser.parse_args().browser, credentials_dir)
