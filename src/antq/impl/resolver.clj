(ns ^:no-doc antq.impl.resolver
  "What antq needs from tools.deps: where the user config lives, git url deduction and POM reading.
  Jolt has no tools.deps and loads resolver.jolt instead, keep the two in step."
  (:require
   [antq.util.bb :refer [if-bb]]
   [babashka.fs :as fs]
   [clojure.data.xml :as xml]
   [clojure.java.io :as io]
   [clojure.string :as str]
   [clojure.tools.deps :as deps]
   [clojure.tools.deps.edn :as deps-edn]
   [clojure.tools.deps.extensions :as ext]
   [clojure.tools.deps.extensions.git :as git]
   [clojure.tools.deps.extensions.pom :as ext.pom]
   [clojure.tools.gitlibs :as gitlibs])
  (:import
   java.io.File))

(if-bb (require '[babashka.deps.maven :as deps.maven]) nil)

(def description
  "Names the resolver in the user agent."
  (let [version-line (->> (io/resource "META-INF/maven/org.clojure/tools.deps/pom.properties")
                          slurp
                          (str/split-lines)
                          (filter #(str/starts-with? % "version="))
                          first)]
    (str "tools.deps/" (-> version-line
                           (str/replace "version=" "")
                           str/trim))))

(defn parse-xml
  [^String s]
  (xml/parse-str s))

(defn user-deps-path
  []
  (deps-edn/user-deps-path))

(defn auto-git-url
  [lib]
  (git/auto-git-url lib))

(defn root-file-names
  "Returns the names of the files at the root of a git repository at rev, or nil when it has no such rev."
  [url lib rev]
  (when-let [dir (binding [*err* (java.io.StringWriter.)]
                   (gitlibs/procure url lib rev))]
    (seq (.list (io/file dir)))))

(defn pom-file
  "Returns where the POM of a Maven lib is, or would be, in the local repository.
  Downloads it when it is missing and throws when that fails."
  ^File
  [lib version repos]
  (let [coord {:mvn/version version}
        config {:mvn/repos repos}
        {:keys [base path]} (deps/lib-location lib coord config)
        artifact-id (first (str/split (name lib) #"\$"))
        file (fs/file base path (str artifact-id "-" version ".pom"))]
    (when-not (fs/exists? file)
      ;; Reading a Maven coordinate's dependencies caches its POM, which is the
      ;; only route tools.deps offers to the POM itself.
      (ext/coord-deps lib coord :mvn config))
    file))

(defn pom-model
  "Returns the effective `:deps` (lib and coordinate pairs) and `:repositories` of a POM file."
  [^File file repos]
  (let [model (ext.pom/read-model-file file {:mvn/repos repos})]
    {:deps (ext.pom/model-deps model)
     :repositories (if-bb
                    (update-vals (deps.maven/model-repos model) #(select-keys % [:url]))
                    ((requiring-resolve 'antq.util.aether/model-repositories) model))}))
