package com.preflight.mapper;

import com.preflight.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface UserMapper {
    User findById(@Param("id") Long id);

    User findByEmail(@Param("email") String email);

    int insert(User user);

    List<User> findStudentsByCourse(@Param("courseId") Long courseId);
}
