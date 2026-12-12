package org.joml;
public class Matrix3x2fStack {
  public float sx=1,sy=1,tx=0,ty=0; private final java.util.ArrayDeque<float[]> st=new java.util.ArrayDeque<>();
  public int depth(){return st.size();}
  public Matrix3x2fStack pushMatrix(){ st.push(new float[]{sx,sy,tx,ty}); return this; }
  public Matrix3x2fStack popMatrix(){ if(st.isEmpty()) throw new IllegalStateException("popMatrix on empty stack"); float[] f=st.pop(); sx=f[0];sy=f[1];tx=f[2];ty=f[3]; return this; }
  public Matrix3x2fStack translate(float x,float y){ if(!Float.isFinite(x)||!Float.isFinite(y)) throw new IllegalStateException("non-finite translate "+x+","+y); tx+=sx*x; ty+=sy*y; return this; }
  public Matrix3x2fStack scale(float x,float y){ if(!Float.isFinite(x)||!Float.isFinite(y)||x<=0||y<=0) throw new IllegalStateException("bad scale "+x+","+y); sx*=x; sy*=y; return this; }
}
