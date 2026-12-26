package io.github.y15173334444.create_schematic_compute.graph;

import java.util.List;

/**
 * FORMULA 脚本 AST(决策文档 docs/formula-budget-syntax-decisions.md §五):
 * 语句树 + RPN 叶子——表达式不建树,直接携带编译后的 RPN(单一栈机)。
 * {@code @output} 是解析期声明,不是 AST 节点(hoist 语义,防止运行时动态引脚)。
 * FORMULA script AST (decisions doc §五): statement tree + RPN leaves — expressions
 * carry compiled RPN directly (single stack machine). @output is a parse-time
 * declaration, never an AST node (hoist semantics, prevents runtime-dynamic pins).
 */
public final class FormulaAst {

    /** 语句 / statement */
    public sealed interface Stmt permits AssignStmt, ExprStmt, RepeatStmt, WhileStmt,
            IfStmt, BreakStmt, ContinueStmt {}

    /**
     * 赋值语句。 / Assignment.
     * @param var 目标变量名 / target variable name
     * @param rpn 赋值右侧表达式的逆波兰式 / right-hand expression in reverse Polish notation
     */
    public record AssignStmt(String var, List<Object> rpn) implements Stmt {}

    /**
     * 独立表达式。未声明输出时，最后一个顶层独立表达式提供默认输出。
     * / Without an explicit output, the last standalone top-level expression supplies the default output.
     * @param rpn 表达式的逆波兰式 / expression in reverse Polish notation
     */
    public record ExprStmt(List<Object> rpn) implements Stmt {}

    /**
     * 定长循环 {@code repeat N { ... }}。 / Fixed-count loop.
     * @param count 指定的非负迭代次数 / requested nonnegative iteration count
     * @param body 每轮执行的语句 / statements executed on each iteration
     */
    public record RepeatStmt(long count, List<Stmt> body) implements Stmt {}

    /**
     * 条件循环 {@code while (cond) { ... }}。 / Conditional loop.
     * @param condRpn 每轮开始前求值的条件逆波兰式 / condition in RPN evaluated before each iteration
     * @param body 条件为真时执行的循环体 / loop body executed while the condition is true
     */
    public record WhileStmt(List<Object> condRpn, List<Stmt> body) implements Stmt {}

    /**
     * 条件分支 {@code if (cond) { ... } else { ... }}。 / Conditional branch.
     * @param condRpn 分支条件的逆波兰式 / branch condition in RPN
     * @param body 条件为真时执行的语句 / statements executed when the condition is true
     * @param elseBody 条件为假时执行的语句，省略 {@code else} 时为空列表
     *                 / statements executed when false, empty if {@code else} is omitted
     */
    public record IfStmt(List<Object> condRpn, List<Stmt> body, List<Stmt> elseBody) implements Stmt {}

    /** 退出最内层循环。 / Exit the innermost loop. */
    public record BreakStmt() implements Stmt {}

    /** 跳到最内层循环下一轮。 / Skip to the next iteration of the innermost loop. */
    public record ContinueStmt() implements Stmt {}

    private FormulaAst() {}
}
