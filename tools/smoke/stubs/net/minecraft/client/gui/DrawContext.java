package net.minecraft.client.gui;
import net.minecraft.client.font.TextRenderer; import org.joml.Matrix3x2fStack; import java.util.*;
public class DrawContext {
  public static int W=854,H=480; public static final List<String> violations=new ArrayList<>();
  public final Matrix3x2fStack m=new Matrix3x2fStack(); public int fills,texts,scissor,grads; public float minX=1e9f,minY=1e9f,maxX=-1e9f,maxY=-1e9f;
  public final java.util.List<String> drawn=new java.util.ArrayList<>(); public void reset(){drawn.clear();fills=0;texts=0;grads=0;minX=minY=1e9f;maxX=maxY=-1e9f;}
  private void box(int x1,int y1,int x2,int y2,int col){
    if(((col>>>24))==0) return;
    float a=m.sx*x1+m.tx,b=m.sy*y1+m.ty,c=m.sx*x2+m.tx,d=m.sy*y2+m.ty;
    if(!Float.isFinite(a+b+c+d)) violations.add("non-finite rect");
    minX=Math.min(minX,Math.min(a,c));minY=Math.min(minY,Math.min(b,d));maxX=Math.max(maxX,Math.max(a,c));maxY=Math.max(maxY,Math.max(b,d)); }
  public void fill(int a,int b,int c,int d,int e){ fills++; box(a,b,c,d,e);}
  public void fillGradient(int a,int b,int c,int d,int e,int f){ grads++; fills++; box(a,b,c,d,Math.max(e,f)); }
  public int drawText(TextRenderer t,net.minecraft.text.OrderedText o,int x,int y,int c,boolean sh){ return drawText(t,o.toString(),x,y,c,sh);}
  public int drawText(TextRenderer t,String s,int x,int y,int c,boolean sh){ texts++; drawn.add(s); if((c>>>24)<4) violations.add("text alpha<4 would render opaque: '"+s+"'"); return 0; }
  public Matrix3x2fStack getMatrices(){return m;}
  public void enableScissor(int a,int b,int c,int d){ scissor++; } public void disableScissor(){ if(--scissor<0) throw new IllegalStateException("disableScissor without enable"); }
  public int getScaledWindowWidth(){return W;} public int getScaledWindowHeight(){return H;}
}
