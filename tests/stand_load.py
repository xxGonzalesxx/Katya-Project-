"""Small repeatable HTTPS read test on the isolated DormHub stand."""
from concurrent.futures import ThreadPoolExecutor
from http.client import HTTPSConnection
from pathlib import Path
from statistics import median
from time import perf_counter
import json
import ssl

tls = ssl.create_default_context(cafile=str(Path.home()/'.config/dormhub/stand/tls/server.crt'))

def series(count):
    client = HTTPSConnection('localhost',8443,context=tls,timeout=10)
    times = []
    try:
        for i in range(count):
            start = perf_counter()
            client.request('GET','/api/news')
            response = client.getresponse()
            body = json.loads(response.read())
            if response.status != 200 or not isinstance(body,list):
                raise ValueError(response.status)
            times.append((perf_counter()-start)*1000)
    finally:
        client.close()
    return times

if __name__ == '__main__':
    series(20)
    for users in (1,5,10):
        start = perf_counter()
        with ThreadPoolExecutor(max_workers=users) as pool:
            elapsed = sorted(t for batch in pool.map(series,[200//users]*users) for t in batch)
        print(f'{users} clients / {len(elapsed)} OK / {len(elapsed)/(perf_counter()-start):.1f} req/s / '
              f'median {median(elapsed):.2f} ms / p95 {elapsed[189]:.2f} ms')
