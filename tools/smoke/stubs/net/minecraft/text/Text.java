package net.minecraft.text;
public interface Text { OrderedText asOrderedText();
  static Text literal(String s){ return () -> new OrderedText(){ public String toString(){ return s; } }; } }
