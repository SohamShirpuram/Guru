"""Run from repo root. Disposable TLS services and a 512 MiB production JVM."""
import json, os, secrets, subprocess, tempfile, time, urllib.request
from pathlib import Path

def run(*args):
    return subprocess.check_output(args, text=True).strip()

def docker(*args):
    return run('docker', *args)

net = 'jana-test-' + secrets.token_hex(5)
containers = []
for key in ('POSTGRES_PASSWORD','DB_PASSWORD','MIGRATION_PASSWORD','JANA_REDIS_PASSWORD'):
    os.environ[key] = secrets.token_hex(24)
os.environ.update(JANA_DB_PASSWORD=os.environ['DB_PASSWORD'],
                  JANA_MIGRATION_PASSWORD=os.environ['MIGRATION_PASSWORD'])

def start(alias, *args):
    cid = docker('run','-d','--network',net,'--network-alias',alias,*args)
    containers.append(cid)
    return cid

with tempfile.TemporaryDirectory(dir='.local') as tmp:
    path = Path(tmp).resolve()
    pub = path/'public'
    pub.mkdir()
    run(r'C:\Program Files\Git\usr\bin\openssl.exe','req','-x509','-nodes','-newkey','rsa:2048',
        '-days','1','-subj','/CN=postgres','-addext','subjectAltName=DNS:postgres,DNS:redis',
        '-keyout',path/'key','-out',pub/'root.crt')
    run('keytool','-importcert','-noprompt','-file',pub/'root.crt','-keystore',pub/'store',
        '-storepass','changeit','-alias','test')
    signing = path / "test-signing"
    signing.mkdir()
    run(r"C:\Program Files\Git\usr\bin\openssl.exe","genpkey","-algorithm","RSA","-pkeyopt","rsa_keygen_bits:2048","-out",signing/"tmp.pem")
    run(r"C:\Program Files\Git\usr\bin\openssl.exe","pkcs8","-topk8","-nocrypt","-in",signing/"tmp.pem","-outform","DER","-out",signing/"active.pk8")
    (signing/"tmp.pem").unlink()
    docker('network','create','--internal',net)
    try:
        certs = path / 'certs'
        certs.mkdir()
        import shutil
        shutil.copytree(pub,certs/'public')
        shutil.copy(path/'key',certs/'key')
        pg = start('postgres','-v',f'{certs}:/cert:ro','-v',f'{Path("infra/init.sh").resolve()}:/docker-entrypoint-initdb.d/init.sh:ro',
            '-e','POSTGRES_DB=janaseva','-e','POSTGRES_PASSWORD','-e','DB_PASSWORD','-e','MIGRATION_PASSWORD',
            'pgvector/pgvector:pg17','sh','-ec','cp /cert/key /tmp/key; chmod 600 /tmp/key; chown postgres /tmp/key; exec docker-entrypoint.sh postgres -c ssl=on -c ssl_cert_file=/cert/public/root.crt -c ssl_key_file=/tmp/key')
        start('redis','-v',f'{certs}:/cert:ro','-e','JANA_REDIS_PASSWORD','redis:7-alpine','sh','-ec',
              'exec redis-server --requirepass "$JANA_REDIS_PASSWORD" --port 0 --tls-port 6379 --tls-auth-clients no --tls-key-file /cert/key --tls-cert-file /cert/public/root.crt --tls-ca-cert-file /cert/public/root.crt')
        for _ in range(35):
            if subprocess.run(['docker','exec',pg,'pg_isready','-h','127.0.0.1'],capture_output=True).returncode == 0:
                break
            time.sleep(1)
        app = start('api','-v',f'{signing}:/signing:ro','-e','JANA_PROD_KEYS=/signing',
            '-e','JANA_JWT_ISSUER=https://smoke.invalid',
            '-e','JANA_OTP_HMAC_SECRET=' + secrets.token_hex(24),
            '-e','JANA_MFA_ENCRYPTION_KEY=' + secrets.token_hex(24),
            '-e','JANA_AUDIT_HMAC_SECRET=' + secrets.token_hex(24),
            '--memory','512m','-v',f'{pub}:/trust:ro',
            '-e','JAVA_TOOL_OPTIONS=-Duser.home=/tmp -Djavax.net.ssl.trustStore=/trust/store -Djavax.net.ssl.trustStorePassword=changeit',
            '-e','SPRING_DATASOURCE_HIKARI_DATA_SOURCE_PROPERTIES_SSLROOTCERT=/trust/root.crt',
            '-e','JANA_PG_HOST=postgres','-e','JANA_DATABASE=janaseva','-e','JANA_REDIS_HOST=redis',
            '-e','JANA_DB_PASSWORD','-e','JANA_MIGRATION_PASSWORD','-e','JANA_REDIS_PASSWORD',
            '-v',f'{pub}:/tmp/.postgresql:ro','jana-final:verify')
        for _ in range(60):
            if docker('inspect','-f','{{.State.Running}}',app) != 'true':
                print(subprocess.run(['docker','logs',app],capture_output=True,text=True).stdout)
                print(subprocess.run(['docker','logs',app],capture_output=True,text=True).stderr)
                raise RuntimeError('production startup failed')
            probe = subprocess.run(['docker','exec',app,'wget','-qO-','http://127.0.0.1:8080/actuator/health'],capture_output=True)
            if probe.returncode == 0 and json.loads(probe.stdout.decode()).get('status') == 'UP':
                break
            time.sleep(1)
        else:
            raise RuntimeError('health timeout')
        print('UP',docker('exec',app,'id'),docker('stats','--no-stream','--format','{{.MemUsage}}',app))
        print('Peak bytes',docker('exec',app,'cat','/sys/fs/cgroup/memory.peak'))
        docker('stop','-t','25',app)
        state = docker('inspect','-f','{{.State.ExitCode}} {{.State.OOMKilled}}',app)
        print(state)
        if state not in ('143 false','0 false'):
            raise RuntimeError(state)
    finally:
        for cid in reversed(containers):
            docker('rm','-fv',cid)
        docker('network','rm',net)
