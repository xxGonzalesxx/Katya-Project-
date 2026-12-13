"""Measure JSON response size and latency with two datasets in a disposable database."""
import json
import os
import secrets
from statistics import median
import subprocess
from time import perf_counter
from uuid import uuid4

from demo import Client, DOCKER, ROOT, server


def run():
    database = 'dormhub_it_' + uuid4().hex
    env = dict(os.environ, DEMO_ADMIN_PASSWORD=secrets.token_urlsafe(16),
               DEMO_STUDENT_PASSWORD=secrets.token_urlsafe(16))
    def docker(*args):
        subprocess.run(DOCKER + list(args), cwd=ROOT, check=True, stdout=subprocess.DEVNULL)
    docker('createdb', '-U', 'postgres', database)
    try:
        with server(database,env) as base:
            admin = Client(base)
            admin.login('admin', env)
            previous = 0
            for count in (30, 300):
                # Generated integers only. One bill and one announcement per synthetic resident.
                docker('psql','-U','postgres','-d',database,'-v','ON_ERROR_STOP=1','-c',f"""
                    insert into announcements(title,content,created_at)
                    select 'Собрание ' || i, repeat('Текст объявления. ',10),now()
                    from generate_series({previous+1},{count}) i;
                    with students as (
                      insert into users(email,password,role,is_active,email_verified)
                      select 'test' || i || '@example.test','disabled','STUDENT',false,true
                      from generate_series({previous+1},{count}) i returning user_id
                    ), residents as (
                      insert into residency select user_id,true from students returning user_id
                    )
                    insert into housing_bills(id,user_id,period,kopecks)
                    select gen_random_uuid(),user_id,'2026-12-01',150000 from residents;
                """)
                previous = count
                for path in ('/news','/housing/admin/bills'):
                    samples = []
                    sizes = []
                    for attempt in range(35):
                        started = perf_counter()
                        with admin.http.open(base+'/api'+path,timeout=10) as response:
                            body = response.read()
                        data = json.loads(body)
                        elapsed = (perf_counter()-started)*1000
                        if path == '/news':
                            assert len(data) == count
                        else:
                            assert data['count'] == count and len(data['rows']) == 20
                            assert data['total'] == count * 150000
                        if attempt >= 5:
                            samples.append(elapsed)
                            sizes.append(len(body))
                    print(count,path,'median',round(median(samples),2),'ms',int(median(sizes)),'bytes')
    finally:
        docker('dropdb','-U','postgres',database)


if __name__ == '__main__':
    run()
