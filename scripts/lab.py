"""PostgreSQL lab. Local isolated cluster only. Requires psycopg[binary] 3.3.10."""
import os, sys, pathlib, psycopg, uuid, time, random, statistics, platform, threading, concurrent.futures as cf, json
from uuid import uuid4 as uid

root=pathlib.Path(__file__).resolve().parents[1]
db='lab_'+uid().hex
def connect(name=None):
    return psycopg.connect(host='127.0.0.1', user='sendly', password=os.environ['DB_PASSWORD'], dbname=name or db,autocommit=True)
def query(c,sql,*params):
    return c.execute(sql,params).fetchone()[0]
def setup():
    with connect('postgres') as owner:
        owner.execute('create database '+db)
    return connect()
def migrate(c,lo,hi):
    for p in sorted((root/'backend/src/main/resources/db/migration').glob('V*.sql')):
        if lo<=int(p.name.split('__')[0][1:])<=hi:
            with c.transaction(): c.execute(p.read_text())
def actor(c,admin=False):
    return query(c,"insert into member(email,role,password_hash) values(%s,%s,%s) returning id",str(uid())+'@example.test','ADMIN' if admin else 'USER','$2a$12$'+'x'*53)
def wallet(c,a,cur='USD'):
    return query(c,"insert into wallet(owner_id,currency_code) values(%s,%s) returning id",a,cur)
def post(c,a,x,y,n,k=None,cur='USD',rev=0):
    return query(c,'select post_simulation(%s,%s,%s,%s,%s,%s,%s,%s,%s)',a,rev,'TRANSFER' if x else 'FUND',k or uid(),uid(),x,y,cur,n)
def balance(c,x):return query(c,'select balance from wallet_balance where id=%s',x)
def race(*jobs):
    gate=threading.Barrier(len(jobs))
    def task(fn):
        with connect() as conn:
            gate.wait(timeout=10)
            try:return fn(conn)
            except psycopg.Error as e:return e.sqlstate
    with cf.ThreadPoolExecutor(len(jobs)) as pool:return list(pool.map(task,jobs))
def reject(state,fn):
    try:fn()
    except psycopg.Error as e:
        assert e.sqlstate==state,(e.sqlstate,state)
        return
    raise AssertionError('expected '+state)
def phase3(c):
    global a,b,u,v,x,y,original
    a,b,u,v=[actor(c,i<2) for i in range(4)]
    x,y=wallet(c,u),wallet(c,v)
    k=uid()
    original=post(c,a,None,x,100,k)
    results=race(lambda d:post(d,a,None,x,30),lambda d:post(d,u,x,y,40))
    assert all(isinstance(r,uuid.UUID) for r in results) and balance(c,x)==90 and balance(c,y)==40
    results=race(lambda d:post(d,a,None,x,100,k),lambda d:d.execute("update wallet set status='SUSPENDED' where id=%s",(x,)).rowcount)
    assert results==[original,1] and post(c,a,None,x,100,k)==original
    c.execute("update wallet set status='ACTIVE' where id=%s",(x,))
    c.execute("update member set revision=1 where id=%s",(a,))
    reject('P3002',lambda:post(c,a,None,x,100,k))
    c.execute("grant execute on function post_simulation(uuid,bigint,text,uuid,uuid,uuid,uuid,text,bigint) to sendly_app")
    c.execute("set role sendly_app")
    reject('P3002',lambda:post(c,u,None,x,10))
    reject('42501',lambda:c.execute("delete from posting where false"))
    # A role is asserted by the trusted application. A valid admin actor is accepted.
    for i in range(3):post(c,b,None,y,10000000)
    c.execute('reset role')
    assert balance(c,y)==30000040
    print('V4 audit passed: concurrent funding/spend, duplicate vs suspension, stale revision, direct role and 30,000,000 gross issuance')
def run():
    c=setup()
    try:
        migrate(c,1,4);phase3(c)
        if len(sys.argv)>1 and sys.argv[1]=='audit':return
        phase4(c)
    finally:
        c.close()
        with connect('postgres') as owner:owner.execute('drop database '+db)
run()
