package com.reading.platform.app.reader

/**
 * 整屏分页：把章节正文包进 #rp-root，用 CSS 多列排成横向排列的「页」，
 * 翻页只改 translateX，不重新加载页面，因此没有闪烁、滚动位置也不会丢。
 *
 * 尺寸来源：由 Kotlin 传 CSS 像素宽高（View 宽高 ÷ density）。
 * 踩过的坑：
 * 1. 直接用 View 的物理像素当 CSS 像素，列比屏幕宽一倍，正文被右侧裁掉；
 * 2. 改用 documentElement.clientHeight / window.innerHeight 也不可靠——有 viewport meta 时
 *    实测给出 3717 / 672，和 WebView 可见高度（约 556 CSS px）都不一致，页面底部半行被切；
 *    只有 View 尺寸换算出来的值才和屏幕完全吻合。
 */
object ReaderPaging {

    /** 初始化分页，wCss/hCss 为 CSS 像素宽高，返回本章总页数 */
    fun initJs(t: ReaderTypography, wCss: Int, hCss: Int): String = """
        (function(){
          var body=document.body;
          if(!body){return 1;}
          var w=$wCss,h=$hCss;
          if(w<=0||h<=0){return 1;}
          var fs=parseFloat(getComputedStyle(body).fontSize)||${t.fontSize};
          var m=Math.round(fs*${marginRatio(t)});
          var root=document.getElementById('rp-root');
          if(!root){
            root=document.createElement('div');
            root.id='rp-root';
            while(body.firstChild){root.appendChild(body.firstChild);}
            body.appendChild(root);
          }
          document.documentElement.style.overflow='hidden';
          body.style.overflow='hidden';
          body.style.height=h+'px';
          root.style.cssText='box-sizing:border-box;width:'+w+'px;height:'+h+'px;'+
            'padding:16px '+m+'px 22px '+m+'px;'+
            'column-width:'+(w-2*m)+'px;column-gap:'+(2*m)+'px;column-fill:auto;'+
            'will-change:transform;transition:transform .18s ease-out;transform:translateX(0px);';
          var pages=Math.max(1,Math.round(root.scrollWidth/w));
          window.__rp={w:w,h:h,pages:pages,page:0};
          return pages;
        })()
    """.trimIndent()

    /** 翻到指定页（页索引从 0 开始），返回当前页 */
    fun gotoJs(page: Int): String = """
        (function(){
          if(!window.__rp){return 0;}
          var p=Math.max(0,Math.min($page,window.__rp.pages-1));
          var root=document.getElementById('rp-root');
          if(root){root.style.transform='translateX('+(-p*window.__rp.w)+'px)';}
          window.__rp.page=p;
          return p;
        })()
    """.trimIndent()

    /** 字号/边距变化后重算页数，保持当前阅读位置，返回总页数 */
    fun recountJs(t: ReaderTypography, wCss: Int, hCss: Int): String = """
        (function(){
          var root=document.getElementById('rp-root');
          if(!root||!window.__rp){return 1;}
          var body=document.body;
          var w=$wCss,h=$hCss;
          if(w<=0||h<=0){return 1;}
          var fs=parseFloat(getComputedStyle(body).fontSize)||${t.fontSize};
          var m=Math.round(fs*${marginRatio(t)});
          body.style.height=h+'px';
          root.style.width=w+'px';
          root.style.height=h+'px';
          root.style.padding='16px '+m+'px 22px '+m+'px';
          root.style.columnWidth=(w-2*m)+'px';
          root.style.columnGap=(2*m)+'px';
          window.__rp.w=w;window.__rp.h=h;
          var pages=Math.max(1,Math.round(root.scrollWidth/w));
          window.__rp.pages=pages;
          if(window.__rp.page>pages-1){window.__rp.page=pages-1;}
          root.style.transform='translateX('+(-window.__rp.page*w)+'px)';
          return pages;
        })()
    """.trimIndent()

    /** 左右留白与字号的比例：紧凑 1.0 / 标准 1.2 / 宽松 1.6 */
    private fun marginRatio(t: ReaderTypography): String = when (t.marginLevel) {
        0 -> "1.0"
        2 -> "1.6"
        else -> "1.2"
    }
}