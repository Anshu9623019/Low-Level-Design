package LLD_Interview_Questions.Easy.FileSystem;

import org.w3c.dom.Node;

import java.io.File;
import java.util.*;

public class FileSystemMain {

        public static void main(String[] args) {
            FileSystem fs = new FileSystem();

            fs.createDirectory("/home", "user");
            fs.createDirectory("/home/user", "docs");

            fs.createFile(
                    "/home/user/docs",
                    "notes.txt",
                    "LLD interview preparation"
            );

            System.out.println(
                    fs.readFile("/home/user/docs", "notes.txt")
            );

            System.out.println(fs.ls("/home/user/docs"));

            fs.move(
                    "/home/user/docs",
                    "/home/user",
                    "notes.txt"
            );

            System.out.println(fs.ls("/home/user"));
            System.out.println(
                    fs.resolvePath("/home/user/notes.txt").getPath()
            );
        }

}

abstract class FileSystemNode {
    protected String name;
    protected Directory parent;

    protected FileSystemNode(String name, Directory parent) {
        this.name = name;
        this.parent = parent;
    }

    public String getName() {
        return name;
    }

    public Directory getParent() {
        return parent;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setParent(Directory parent) {
        this.parent = parent;
    }

    public String getPath() {
        if (parent == null) {
            return "/";
        }

        String parentPath = parent.getPath();

        return parentPath.equals("/")
                ? parentPath + name
                : parentPath + "/" + name;
    }
}

class FileNode extends FileSystemNode {
    private String content;

    public FileNode(String name, Directory parent, String content) {
        super(name, parent);
        this.content = content;
    }

    public String readContent() {
        return content;
    }

    public void writeContent(String content) {
        this.content = content;
    }
}


class Directory extends FileSystemNode {
    private final Map<String, FileSystemNode> children =
            new HashMap<>();

    public Directory(String name, Directory parent) {
        super(name, parent);
    }

    public void addChild(FileSystemNode node) {
        if (children.containsKey(node.getName())) {
            throw new IllegalArgumentException(
                    "Entry already exists: " + node.getName());
        }

        children.put(node.getName(), node);
        node.setParent(this);
    }

    public FileSystemNode getChild(String name) {
        return children.get(name);
    }

    public FileSystemNode removeChild(String name) {
        return children.remove(name);
    }

    public List<String> listChildren() {
        List<String> names = new ArrayList<>(children.keySet());
        Collections.sort(names);
        return names;
    }

    public boolean isEmpty() {
        return children.isEmpty();
    }
}

class FileSystem {
    private final Directory root = new Directory("", null);

    public FileSystemNode resolvePath(String path) {
        if (path == null || !path.startsWith("/")) {
            throw new IllegalArgumentException(
                    "An absolute path is required");
        }

        if (path.equals("/")) {
            return root;
        }

        String[] parts = path.split("/");
        Directory current = root;

        for (int i = 1; i < parts.length; i++) {
            String part = parts[i];

            if (part.isEmpty()) {
                continue;
            }

            FileSystemNode child = current.getChild(part);

            if (child == null) {
                throw new NoSuchElementException(
                        "Path not found: " + path);
            }

            if (i == parts.length - 1) {
                return child;
            }

            if (!(child instanceof Directory)) {
                throw new IllegalArgumentException(
                        "Path component is not a directory: " + part);
            }

            current = (Directory) child;
        }

        return root;
    }

    public boolean createFile(String path, String name, String content) {
        validateName(name);

        FileSystemNode node = resolvePath(path);

        if (!(node instanceof Directory parent)) {
            throw new IllegalArgumentException(
                    "Parent path must be a directory");
        }

        if (parent.getChild(name) != null) {
            throw new IllegalArgumentException(
                    "Entry already exists: " + name);
        }

        FileNode file = new FileNode(name, parent, content);
        parent.addChild(file);

        return true;
    }

    public boolean createDirectory(String parentPath, String name) {
        validateName(name);

        FileSystemNode node = resolvePath(parentPath);

        if (!(node instanceof Directory parentDir)) {
            throw new IllegalArgumentException(
                    "Parent path is not a directory: " + parentPath
            );
        }

        if (parentDir.getChild(name) != null) {
            throw new IllegalArgumentException(
                    "Entry already exists: " + name
            );
        }

        Directory newDirectory = new Directory(name, parentDir);
        parentDir.addChild(newDirectory);

        return true;
    }

    public String readFile(String path, String name) {
        FileSystemNode node = resolvePath(path);

        if (!(node instanceof Directory directory)) {
            throw new IllegalArgumentException(
                    "Path must point to a directory");
        }

        FileSystemNode child = directory.getChild(name);

        if (child == null) {
            throw new NoSuchElementException(
                    "File not found: " + name);
        }

        if (!(child instanceof FileNode file)) {
            throw new IllegalArgumentException(
                    "Path refers to a directory, not a file");
        }

        return file.readContent();
    }

    public boolean deleteFile(String path, String name) {
        FileSystemNode node = resolvePath(path);

        if (!(node instanceof Directory parent)) {
            throw new IllegalArgumentException(
                    "Path must point to a directory");
        }

        FileSystemNode child = parent.getChild(name);

        if (child == null) {
            throw new NoSuchElementException(
                    "Entry not found: " + name);
        }

        if (!(child instanceof FileNode)) {
            throw new IllegalArgumentException(
                    "Entry is not a file: " + name);
        }

        parent.removeChild(name);
        child.setParent(null);

        return true;
    }

    public boolean move(String source, String destination, String name) {
        FileSystemNode sourceNode = resolvePath(source);
        FileSystemNode destinationNode = resolvePath(destination);

        if (!(sourceNode instanceof Directory sourceDir)
                || !(destinationNode instanceof Directory destinationDir)) {
            throw new IllegalArgumentException(
                    "Source and destination must be directories");
        }

        FileSystemNode node = sourceDir.getChild(name);

        if (node == null) {
            throw new NoSuchElementException(
                    "Source entry not found: " + name);
        }

        if (destinationDir.getChild(name) != null) {
            throw new IllegalArgumentException(
                    "Destination already contains: " + name);
        }

        // Prevent moving a directory inside itself or its descendants.
        if (node instanceof Directory) {
            Directory current = destinationDir;

            while (current != null) {
                if (current == node) {
                    throw new IllegalArgumentException(
                            "Cannot move a directory into itself "
                                    + "or its descendants");
                }

                current = current.getParent();
            }
        }

        // All validations passed. Now mutate the tree.
        sourceDir.removeChild(name);
        destinationDir.addChild(node);

        return true;
    }

    public List<String> ls(String path) {
        FileSystemNode node = resolvePath(path);

        if (!(node instanceof Directory directory)) {
            throw new IllegalArgumentException(
                    "Path must point to a directory");
        }

        return directory.listChildren();
    }
    private void validateName(String name) {
        if (name == null
                || name.isBlank()
                || name.contains("/")
                || name.equals(".")
                || name.equals("..")) {
            throw new IllegalArgumentException(
                    "Invalid entry name: " + name);
        }
    }


}
