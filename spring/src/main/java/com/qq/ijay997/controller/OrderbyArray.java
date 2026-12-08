package com.qq.ijay997.controller;

import java.util.Arrays;

public class OrderbyArray {
    public static int[] orderArray(int[] array){
        if (array == null || array.length == 1 ) return array;

        int length = array.length;
        for (int i = 0; i < length; i++) {
            for (int j = i; j < length; j++) {
                if(array[i] > array[j]) {
                    int s = array[i];
                    array[i] = array[j];
                    array[j] = s;
                }
            }
        }

        return array;
    }

    public static int[] orderArray1(int[] array) {
        for (int i = 0; i < array.length; i++) {
            for (int j = i; j < array.length; j++) {
                if (array[i] > array[j]) {
                    int s = array[i];
                    array[i] = array[j];
                    array[j] = s;
                }
            }
        }
        return array;
    }



    public static void main(String[] argsqq) {
        int [] array = {2,3,1};
        int[] aaa = {2, 3, 1};
        System.out.println(Arrays.toString(orderArray1(array)));
    }
}
class Person{
     String name="Person";
    int age=0;
}
 class Child extends Person{
    public String grade;
    public static void main(){
        Person p = new Child();
        System.out.println(p.name);
    }
}
