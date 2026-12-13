"""Contract checks with a local SMTP receiver and a copy of the test gateway responses."""
from contextlib import ExitStack
from email import policy
from email.parser import BytesParser
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from queue import Queue
import re
import secrets
from socketserver import StreamRequestHandler, ThreadingTCPServer
import subprocess
from threading import Thread
from uuid import uuid4

from demo import Client, DOCKER, ROOT, check, server


class Mailbox(StreamRequestHandler):
    def handle(self):
        self.wfile.write(b'220 localhost SMTP\r\n')
        while line := self.rfile.readline():
            command = line.split()[0].upper()
            if command == b'DATA':
                self.wfile.write(b'354 Send message\r\n')
                message = BytesParser(policy=policy.default).parsebytes(b''.join(
                    iter(self.rfile.readline, b'.\r\n')))
                self.server.messages.put(message.get_body().get_content())
            elif command == b'QUIT':
                self.wfile.write(b'221 Bye\r\n')
                return
            self.wfile.write(b'250 OK\r\n')


class Gateway(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_POST(self):
        if self.headers.get('Transfer-Encoding') == 'chunked':
            chunks = []
            while size := int(self.rfile.readline().strip(), 16):
                chunks.append(self.rfile.read(size))
                self.rfile.readline()
            self.rfile.readline()
            body = json.loads(b''.join(chunks))
        else:
            body = json.loads(self.rfile.read(int(self.headers['Content-Length'])))
        if self.path == '/ecomm/gw/partner/api/v1/register.do':
            self.server.orders.append(body)
            if self.server.fail_once:
                self.server.fail_once = False
                self.send_error(503)
                return
            reply = {'orderId': self.server.bank_id,
                     'formUrl': 'https://ecomtest.sberbank.ru/pp/pay_ru?orderId=' + self.server.bank_id}
        elif self.path == '/ecomm/gw/partner/api/v1/getOrderStatusExtended.do':
            order = self.server.orders[-1]
            reply = dict(orderNumber=order['orderNumber'], currency='643', amount=self.server.amount,
                         orderStatus=2, errorCode='0')
        else:
            self.send_error(404)
            return
        self.send_response(200)
        self.send_header('Content-Type', 'application/json')
        self.end_headers()
        self.wfile.write(json.dumps(reply).encode())


def run():
    database = 'dormhub_it_' + uuid4().hex
    with ExitStack() as stack:
        mail = stack.enter_context(ThreadingTCPServer(('127.0.0.1', 0), Mailbox))
        mail.messages = Queue()
        bank = stack.enter_context(ThreadingHTTPServer(('127.0.0.1', 0), Gateway))
        bank.fail_once = False
        bank.orders, bank.bank_id, bank.amount = [], str(uuid4()), 123450
        for service in (mail, bank):
            Thread(target=service.serve_forever, daemon=True).start()
            stack.callback(service.shutdown)
        env = dict(os.environ, DEMO_ADMIN_PASSWORD=secrets.token_urlsafe(16),
                   DEMO_STUDENT_PASSWORD=secrets.token_urlsafe(16),
                   SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH='false',
                   SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE='false',
                   SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED='false',
                   SPRING_MAIL_HOST='127.0.0.1', SPRING_MAIL_PORT=str(mail.server_address[1]),
                   DORMHUB_MAIL_FROM='dormhub@example.test', DORMHUB_SBER_USER='test',
                   DORMHUB_SBER_PASSWORD='test',
                   DORMHUB_SBER_ENDPOINT=f'http://127.0.0.1:{bank.server_port}/ecomm/gw/partner/api/v1')
        subprocess.run(DOCKER + ['createdb', '-U', 'postgres', database], cwd=ROOT, check=True)
        stack.callback(subprocess.run, DOCKER + ['dropdb', '-U', 'postgres', database], cwd=ROOT, check=True)
        base = stack.enter_context(server(database, env))
        student, admin, other = Client(base), Client(base), Client(base)
        admin.login('admin', env)
        other.login('student', env)
        address = {'email': 'new@example.test'}
        password = secrets.token_urlsafe(18)
        credentials = dict(address, password=password)
        student.call('POST', '/registration', 204, address)
        student.call('POST', '/auth/login', 401, credentials)
        token = re.search(r'token=([\w-]{43})', mail.messages.get(timeout=5))[1]
        confirmation = dict(token=token, password=password)
        student.call('POST', '/registration/confirm', 204, confirmation)
        student.call('POST', '/registration/confirm', 410, confirmation)
        student.call('POST', '/auth/login', 204, credentials)
        charge = dict(address, period='2026-12', kopecks=bank.amount)
        admin.call('POST', '/housing/admin/invitations', 204, address)
        check.assertIn('пригласили', mail.messages.get(timeout=5))
        admin.call('POST', '/housing/admin/invitations', 204, address)
        check.assertTrue(mail.messages.empty())
        admin.call('POST', '/housing/admin/bills', 409, charge)
        student.call('POST', '/housing/accept', 204)
        admin.call('POST', '/housing/admin/bills', 204, charge)
        admin.call('POST', '/housing/admin/bills', 409, charge)
        bill = student.call('GET', '/housing', 200)['bills'][0]
        path = '/housing/' + bill['id']
        other.call('POST', path + '/checkout', 404)
        first = student.call('POST', path + '/checkout', 200)
        check.assertEqual(student.call('POST', path + '/checkout', 200), first)
        check.assertEqual(len(bank.orders), 1)
        check.assertEqual(bank.orders[0]['amount'], charge['kopecks'])
        bank.amount += 1
        student.call('POST', path + '/refresh', 502)
        check.assertEqual(student.call('GET', '/housing', 200)['bills'][0]['state'], 'PENDING')
        bank.amount -= 1
        student.call('POST', path + '/refresh', 204)
        check.assertEqual(student.call('GET', '/housing', 200)['bills'][0]['state'], 'PAID')
        student.call('POST', path + '/checkout', 409)
        ledger = '/housing/admin/bills'
        student.call('GET', ledger, 403)
        Client(base).call('GET', ledger, 401)
        admin.call('GET', ledger + '?state=INVALID', 400)
        admin.call('GET', ledger + '?page=-1', 400)
        more = {'email': 'second@example.test'}
        second = Client(base)
        second.call('POST', '/registration', 204, more)
        token = re.search(r'token=([\w-]{43})', mail.messages.get(timeout=5))[1]
        second.call('POST', '/registration/confirm', 204, dict(token=token,password=password))
        second.call('POST', '/auth/login', 204, dict(more,password=password))
        admin.call('POST', '/housing/admin/invitations', 204, more)
        second.call('POST','/housing/accept',204)
        admin.call('POST', ledger, 204, dict(more,period='2026-11',kopecks=501))
        admin.call('POST', ledger, 204, dict(more,period='2026-12',kopecks=bank.amount))
        all_bills = admin.call('GET', ledger, 200)
        check.assertEqual((all_bills['count'], all_bills['total'],all_bills['paid'],all_bills['outstanding']),
                          (3,247401,123450,123951))
        check.assertEqual(admin.call('GET',ledger+'?period=2026-11',200)['total'],501)
        check.assertEqual(admin.call('GET',ledger+'?state=OPEN&email=SeCoNd&period=2026-12',200)['count'],1)
        check.assertEqual(admin.call('GET',ledger+'?email=%25',200)['count'],0)
        check.assertEqual(admin.call('GET',ledger+'?page=1',200)['total'],247401)
        bill = second.call('GET','/housing',200)['bills'][0]
        path = '/housing/' + bill['id']
        bank.fail_once = True
        second.call('POST',path+'/checkout',502)
        second.call('POST',path+'/checkout',409)
        check.assertEqual(len(bank.orders),2)
        second.call('POST',path+'/refresh',204)
        check.assertEqual(admin.call('GET',ledger+'?state=PAID',200)['count'],2)
        check.assertEqual(admin.call('GET',ledger,200)['outstanding'],501)
        for year in range(2001,2021):
            admin.call('POST',ledger,204,dict(more,period=f'{year}-01',kopecks=1))
        page = admin.call('GET',ledger+'?page=1',200)
        check.assertEqual((len(page['rows']),page['count'],page['outstanding']),(3,23,521))
        print('PASS: реестр, фильтры, права, две страницы, потеря ответа и сверка по номеру заказа')
        print('PASS: SMTP, одноразовое подтверждение, приглашение, начисление, изоляция жильцов, повтор оплаты и сверка суммы.')


if __name__ == '__main__':
    run()
