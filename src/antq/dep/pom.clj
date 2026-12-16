(ns ^:no-doc antq.dep.pom
  "Clojure CLI"
  (:require
   [antq.constant.project-file :as const.project-file]
   [antq.impl.resolver :as resolver]
   [antq.record :as r]
   [antq.util.dep :as u.dep]
   [antq.util.file :as u.file]
   [antq.util.maven :as u.mvn]
   [antq.util.xml :as u.xml]
   [babashka.fs :as fs])
  (:import
   java.io.File))

(defn extract-repos-from-xml
  [xml]
  (->> xml
       (u.xml/get-tags :repository)
       (map #(u.xml/get-values [:id :url] (:content %)))
       (reduce #(assoc %1 (first %2) {:url (second %2)}) {})))

(defn extract-deps-from-xml-string
  [file-path pom-xml-content-str]
  (let [xml (->> pom-xml-content-str
                 resolver/parse-xml
                 xml-seq)
        repos (extract-repos-from-xml xml)]
    (->> (u.xml/get-tags :dependency xml)
         (map #(u.xml/get-values [:groupId :artifactId :version] (:content %)))
         (filter (fn [[_ _ version]] (seq version)))
         (map (fn [[group-id artifact-id version]]
                (r/map->Dependency {:project :pom
                                    :type :java
                                    :file file-path
                                    :name (str group-id "/" artifact-id)
                                    :version version
                                    :repositories repos}))))))

(defn extract-deps
  [^String file-path ^File file]
  (try
    (let [{:keys [deps repositories]} (resolver/pom-model file u.mvn/default-repos)]
      (for [[dep-name attr] deps]
        (r/map->Dependency {:project :pom
                            :type :java
                            :file file-path
                            :name (str dep-name)
                            :version (:mvn/version attr)
                            :repositories repositories})))
    (catch Exception _
      ;; Fall back to parsing XML
      (extract-deps-from-xml-string
       file-path
       (slurp file)))))

(defn discover-files
  [options]
  (u.dep/project-files
   options {:project-type :pom
            :default-files [const.project-file/maven]}))

(defn load-deps
  [file]
  (extract-deps (u.file/data-friendly-path file)
                (fs/file file)))
