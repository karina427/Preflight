package com.preflight.common;

import lombok.Data;

import java.util.List;

/**
 * 分页返回体，置于 Result.data 中。
 */
@Data
public class PageResult<T> {

    private List<T> list;
    private long total;
    private int page;
    private int size;

    public static <T> PageResult<T> of(List<T> list, long total, int page, int size) {
        PageResult<T> p = new PageResult<>();
        p.list = list;
        p.total = total;
        p.page = page;
        p.size = size;
        return p;
    }
}
