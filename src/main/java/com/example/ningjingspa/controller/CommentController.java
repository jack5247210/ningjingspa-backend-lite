package com.example.ningjingspa.controller;

import com.example.ningjingspa.entity.User;
import com.example.ningjingspa.req.CommentReq;
import com.example.ningjingspa.res.CommentRes;
import com.example.ningjingspa.service.CommentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/comments")
public class CommentController {

    @Autowired
    private CommentService commentService;

    // 新增留言（強制以當前登入者為作者，防止偽冒他人留言）
    @PostMapping
    public ResponseEntity<CommentRes> addComment(@RequestBody CommentReq req, Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User currentUser)) {
            throw new AccessDeniedException("請先登入再留言");
        }
        if (req.getContent() == null || req.getContent().isBlank() || req.getContent().length() > 1000) {
            throw new IllegalArgumentException("留言內容不可為空，且不可超過 1000 字");
        }
        req.setUserId(currentUser.getUserId());
        CommentRes res = commentService.addComment(req);
        return ResponseEntity.ok(res);
    }

    // 取得某篇文章的所有留言
    @GetMapping("/article/{articleId}")
    public ResponseEntity<List<CommentRes>> getCommentsByArticle(@PathVariable("articleId") Integer articleId) {
        List<CommentRes> res = commentService.getCommentsByArticle(articleId);
        return ResponseEntity.ok(res);
    }
}
