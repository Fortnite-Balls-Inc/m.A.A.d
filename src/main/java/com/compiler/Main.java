package com.compiler;

import com.compiler.ast.Program;
import com.compiler.lexer.Lexer;
import com.compiler.lexer.Token;
import com.compiler.optimization.Optimizer;
import com.compiler.parser.BisonLexer;
import com.compiler.parser.Parser;
import com.compiler.semantic.AnalysisResult;
import com.compiler.semantic.SemanticAnalyzer;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

public class Main {
    public static void main(String[] args) {
        try {
            int status = execute(args);
            if (status != 0) System.exit(status);
        } catch (IOException | IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Execution interrupted");
            System.exit(1);
        }
    }

    private static int execute(String[] args)
            throws IOException, InterruptedException {
        if (args.length == 1 &&
                (args[0].equals("--help") || args[0].equals("-h"))) {
            printUsage();
            return 0;
        }
        if (args.length < 2) {
            printUsage();
            return 1;
        }

        String command = args[0];
        switch (command) {
            case "lexer", "lex", "ast", "analysis", "analyze",
                 "optimization", "optimize" -> {
                if (args.length != 2) {
                    printUsage();
                    return 1;
                }
            }
            case "compile" -> {
                if (args.length != 2 &&
                        !(args.length == 4 && args[2].equals("-o"))) {
                    printUsage();
                    return 1;
                }
            }
            case "run" -> {
                if (args.length < 3) {
                    printUsage();
                    return 1;
                }
            }
            default -> {
                System.err.println("Unsupported command: " + command);
                printUsage();
                return 1;
            }
        }

        Path source = Path.of(args[1]);
        if (!source.toString().endsWith(".maad")) {
            throw new IllegalArgumentException("Source is not .maad");
        }

        Program program;
        try (BufferedReader reader = Files.newBufferedReader(source)) {
            Lexer lexer = new Lexer(reader);

            // Stop after lexical analysis.
            if (command.equals("lexer") || command.equals("lex")) {
                Token token;
                do {
                    token = lexer.nextToken();
                    System.out.println(token);
                } while (!token.isEof());
                return 0;
            }

            Parser parser = new Parser(new BisonLexer(lexer));
            parser.setErrorVerbose(true);
            if (!parser.parse() || parser.getNumberOfErrors() != 0) {
                System.err.println("Parsing failed!");
                System.err.printf("Number of errors: %d%n",
                        parser.getNumberOfErrors());
                return 1;
            }
            program = parser.getProgram();
        }

        // Compile and run retain their original full pipeline.
        switch (command) {
            case "ast" -> {
                program.prettyPrint();
                return 0;
            }
            case "compile" -> {
                Path output = args.length == 4
                        ? Path.of(args[3]) : defaultOutputPath(source);
                CompilerOutput.write(program, source, output);
                return 0;
            }
            case "run" -> {
                return ProgramRunner.run(program, source, args[2],
                        Arrays.copyOfRange(args, 3, args.length));
            }
        }

        AnalysisResult analysis = new SemanticAnalyzer().analyze(program);
        if (!analysis.isValid()) {
            for (var diagnostic : analysis.diagnostics()) {
                System.err.println(source + ":" + diagnostic);
            }
            System.err.println("Semantic analysis failed!");
            System.err.printf("Number of errors: %d%n",
                    analysis.diagnostics().size());
            return 1;
        }

        if (command.equals("analysis") || command.equals("analyze")) {
            printAnalysis(analysis);
            return 0;
        }

        var result = new Optimizer().optimize(analysis);
        System.out.println("==== OPTIMIZED AST ====\n");
        result.program().prettyPrint();
        System.out.println("\n==== OPTIMIZATIONS ====");
        result.changes().forEach((name, count) ->
                System.out.printf("%s: %d%n", name, count));
        System.out.printf("Total changes: %d%n", result.countChanges());
        return 0;
    }

    private static void printAnalysis(AnalysisResult analysis) {
        System.out.println("Semantic analysis passed.");

        System.out.println("\n==== VARIABLE TYPES ====");
        analysis.variableTypes().forEach((variable, type) ->
                System.out.printf("%s %s: %s (%s)%n",
                        variable.position(), variable.name(), type,
                        analysis.usedVariables().contains(variable)
                                ? "used" : "unused"));

        System.out.println("\n==== EXPRESSION TYPES ====");
        analysis.expressionTypes().forEach((expression, type) ->
                System.out.printf("%s %s: %s%n", expression.position(),
                        expression.getClass().getSimpleName(), type));
    }

    private static Path defaultOutputPath(Path source) {
        String name = source.getFileName().toString();
        return Path.of(name.replaceFirst("\\.maad$", "") + ".j");
    }

    private static void printUsage() {
        System.err.println("""
                Usage:
                  maad lexer <source.maad>
                  maad ast <source.maad>
                  maad analysis <source.maad>
                  maad optimize <source.maad>
                  maad compile <source.maad> [-o <output.j>]
                  maad run <source.maad> <entry_routine> [<args>...]
                """);
    }
}
