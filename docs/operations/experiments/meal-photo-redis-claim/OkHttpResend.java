import java.net.*;import java.util.concurrent.atomic.*;import okhttp3.*;
public class OkHttpResend{public static void main(String[] a)throws Exception{
 for(boolean reused:new boolean[]{false,true}){
 ServerSocket s=new ServerSocket(0);AtomicInteger n=new AtomicInteger();
 Thread t=new Thread(()->{try{while(true){Socket c=s.accept();new Thread(()->{try{var in=c.getInputStream();byte[] b=new byte[65536];
   while(true){StringBuilder q=new StringBuilder();int r;
     do{r=in.read(b);if(r<0)return;q.append(new String(b,0,r,"ISO-8859-1"));}while(!q.toString().contains("END"));
     if(q.toString().contains("photoEND")){n.incrementAndGet();Thread.sleep(500);c.setSoLinger(true,0);c.close();return;}
     c.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n".getBytes());}}catch(Exception e){}}).start();}}catch(Exception e){}});t.setDaemon(true);t.start();
 OkHttpClient c=new OkHttpClient();String u="http://localhost:"+s.getLocalPort()+"/";
 if(reused)c.newCall(new Request.Builder().url(u).post(RequestBody.create("warmEND".getBytes())).build()).execute().close();
 try{c.newCall(new Request.Builder().url(u).post(RequestBody.create("photoEND".getBytes())).build()).execute();}catch(Exception e){System.out.print(e+" ");}
 System.out.println("reusedConnection="+reused+"  posts="+n.get());}
 System.exit(0);}}
