import ssl,socketserver,threading,email,email.policy,re,subprocess as sp
def start(folder,openssl,keytool):
 sp.run([openssl,'req','-x509','-nodes','-newkey','rsa:2048','-days','1','-subj','/CN=localhost','-addext','subjectAltName=DNS:localhost,IP:127.0.0.1','-keyout','key.pem','-out','cert.pem'],cwd=folder,check=True,capture_output=True)
 sp.run([keytool,'-importcert','-alias','sink','-file','cert.pem','-keystore','test.p12','-storepass','testOnly','-noprompt'],cwd=folder,check=True,capture_output=True)
 ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER);ctx.load_cert_chain(folder/'cert.pem',folder/'key.pem')
 class Handler(socketserver.StreamRequestHandler):
  def handle(self):
   def reply(s):self.wfile.write((s+'\r\n').encode());self.wfile.flush()
   reply('220 localhost');secure=False
   while line:=self.rfile.readline():
    cmd=line.split()[0].upper()
    if cmd==b'EHLO':
     if not secure:reply('250-localhost');reply('250 STARTTLS')
     else:reply('250 localhost')
    elif cmd==b'STARTTLS':
     reply('220 Ready');self.connection=ctx.wrap_socket(self.connection,server_side=True)
     self.rfile=self.connection.makefile('rb');self.wfile=self.connection.makefile('wb');secure=True
    elif cmd==b'DATA':
     reply('354 Send'); data=b''
     while (line:=self.rfile.readline()) not in (b'.\r\n',b''):data+=line
     body=email.message_from_bytes(data,policy=email.policy.default).get_content()
     print('Received message for',email.message_from_bytes(data)['To'],flush=True)
     m=re.search(r'Mục đích: (\w+)\s+Mã yêu cầu: (\d+)\s+OTP: (\d+)',body)
     if m:
      path=folder/(m[1]+'.tmp');path.write_text(m[2]+' '+m[3]);path.replace(folder/m[1])
     reply('250 Stored')
    elif cmd==b'QUIT':reply('221 Bye');break
    else:reply('250 Accepted')
 server=socketserver.ThreadingTCPServer(('127.0.0.1',0),Handler)
 threading.Thread(target=server.serve_forever,daemon=True).start();return server
