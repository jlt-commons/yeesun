(ns ^:no-doc antq.impl.resolver
  "Where the user config lives, git url deduction and Maven downloads, on the resolver built into Jolt."
  (:require
   [babashka.fs :as fs]
   [babashka.process :as process]
   [clojure.string :as str]
   [grenadine.xml :as xml]
   [jolt.deps.git :as git]
   [jolt.mvn-http :as mvn-http])
  (:import
   java.io.File))

(def description
  "Names the resolver in the user agent."
  (str "jolt/" (str/replace (System/getProperty "jolt.version") #"^v" "")))

(defn parse-xml
  [s]
  (xml/parse s))

(defn user-deps-path
  "Same lookup order as tools.deps."
  []
  (str (fs/path (or (not-empty (System/getenv "CLJ_CONFIG"))
                    (some-> (not-empty (System/getenv "XDG_CONFIG_HOME")) (fs/path "clojure"))
                    (fs/path (System/getProperty "user.home") ".clojure"))
                "deps.edn")))

(defn auto-git-url
  [lib]
  (git/infer-git-url lib))

(defn- root-file-names*
  [url tag]
  (fs/with-temp-dir [dir {}]
    (let [git (fn [& args]
                (let [{:keys [exit out]} (apply process/sh
                                                {:extra-env {"GIT_TERMINAL_PROMPT" "0"}}
                                                "git" "-C" (str dir) args)]
                  (when (zero? exit) out)))]
      (when (and (git "init" "--quiet" "--bare")
                 (git "fetch" "--quiet" "--depth" "1" "--filter=blob:none" url (str "refs/tags/" tag)))
        (some-> (git "ls-tree" "--name-only" "FETCH_HEAD") str/split-lines seq)))))

(def ^:private root-file-names-memo (memoize root-file-names*))

(defn root-file-names
  "Returns the names of the files at the root of a git repository at a tag, or nil when it has no such tag.
  Reads only the tree, nothing of the repository is checked out."
  [url _lib tag]
  (root-file-names-memo url tag))

(defn- describe-failure
  [url {:keys [outcome status error]}]
  (str url " — " (or error (some->> status (str "HTTP ")) (name outcome))))

(defn fetch!
  "Downloads path from the first repository that has it to file and returns the file.
  Returns nil when every repository answers that it doesn't have it, throws when one can't be read."
  ^File
  [repos path file]
  (fs/create-dirs (fs/parent file))
  (loop [[url & more] (keep :url (vals repos))
         failures []]
    (if url
      (let [url (str (str/replace url #"/+$" "") "/" path)
            {:keys [outcome] :as res} (mvn-http/fetch* url (str file))]
        (case outcome
          :ok (fs/file file)
          :not-found (recur more failures)
          (recur more (conj failures (describe-failure url res)))))
      (when (seq failures)
        (throw (ex-info (str "Could not fetch " (str/join "; " failures))
                        {:path path}))))))

(defn lib-path
  "Returns the directory of a Maven lib in a repository. A classifier is dropped."
  [lib]
  (let [artifact-id (first (str/split (name lib) #"\$"))]
    (str (str/replace (or (namespace lib) artifact-id) "." "/") "/" artifact-id)))

(defn pom-file
  "Returns where the POM of a Maven lib is, or would be, in the local repository.
  Downloads it when it is missing and throws when that fails."
  ^File
  [lib version repos]
  (let [artifact-id (first (str/split (name lib) #"\$"))
        path (str (lib-path lib) "/" version "/" artifact-id "-" version ".pom")
        file (fs/file (System/getProperty "user.home") ".m2" "repository" path)]
    (when-not (fs/exists? file)
      (fetch! repos path file))
    file))
